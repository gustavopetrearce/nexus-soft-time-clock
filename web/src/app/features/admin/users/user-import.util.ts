import { strFromU8, strToU8, unzipSync, zipSync } from 'fflate';
import * as XLSX from 'xlsx';

import { translateOr } from '../../../core/i18n/translate-or';
import { ROLE_LABELS } from '../roles/role.models';
import { ImportRowRequest, ImportedUser } from './user-import.models';

/**
 * Lectura y generación de los archivos de la importación masiva (iteración 15). La estructura está
 * documentada en docs/iteracion-15-importacion-usuarios/01-especificacion.md.
 *
 * El portal solo revisa la FORMA del archivo (encabezados, número de filas) y lo convierte en filas
 * JSON; toda regla de negocio —duplicados, roles otorgables, turnos, cupo— la valida el servidor en
 * la vista previa, para que no haya dos versiones de las reglas que puedan divergir.
 */

export const MAX_IMPORT_ROWS = 1000;
/** 1000 filas con todas las columnas rondan los 300 KB en CSV; 2 MB deja margen sin aceptar cualquier cosa. */
export const MAX_IMPORT_FILE_BYTES = 2 * 1024 * 1024;

type Field = Exclude<keyof ImportRowRequest, 'row' | 'roles'> | 'roles';

interface ColumnDef {
  header: string;
  field: Field;
  required: boolean;
  date?: boolean;
  /** Celda de texto en la plantilla, para que Excel no quite ceros a la izquierda (`05`, `0001`). */
  text?: boolean;
  /** Valor de ejemplo para la plantilla. */
  example: string;
}

/** Columnas del archivo, en el orden de la plantilla. */
export const IMPORT_COLUMNS: readonly ColumnDef[] = [
  { header: 'email', field: 'email', required: true, example: 'ana.lopez@empresa.com' },
  { header: 'nombre', field: 'firstName', required: true, example: 'Ana' },
  { header: 'apellidos', field: 'lastName', required: true, example: 'López Hernández' },
  { header: 'numero_empleado', field: 'employeeCode', required: false, text: true, example: 'EMP-0001' },
  { header: 'roles', field: 'roles', required: true, example: 'EMPLOYEE' },
  { header: 'telefono', field: 'phone', required: false, text: true, example: '5512345678' },
  { header: 'fecha_nacimiento', field: 'birthDate', required: false, date: true, example: '1990-05-21' },
  { header: 'fecha_ingreso', field: 'hireDate', required: false, date: true, example: '2026-01-15' },
  { header: 'genero', field: 'gender', required: false, example: 'FEMALE' },
  { header: 'direccion', field: 'address', required: false, example: '' },
  { header: 'contacto_emergencia_nombre', field: 'emergencyContactName', required: false, example: '' },
  { header: 'contacto_emergencia_telefono', field: 'emergencyContactPhone', required: false, text: true, example: '' },
  { header: 'codigo_horario', field: 'scheduleCode', required: false, text: true, example: '' },
  { header: 'turno', field: 'shiftName', required: false, example: '' },
  { header: 'codigo_centro', field: 'workSiteCode', required: false, text: true, example: '' },
  { header: 'turno_desde', field: 'shiftFrom', required: false, date: true, example: '' },
  { header: 'turno_hasta', field: 'shiftTo', required: false, date: true, example: '' },
];

export type FileProblem =
  | { code: 'UNSUPPORTED_FILE' }
  | { code: 'FILE_TOO_LARGE'; maxMb: number }
  | { code: 'UNREADABLE_FILE' }
  | { code: 'NO_HEADER' }
  | { code: 'MISSING_COLUMNS'; columns: string[] }
  | { code: 'DUPLICATE_COLUMNS'; columns: string[] }
  | { code: 'EMPTY_FILE' }
  | { code: 'TOO_MANY_ROWS'; rows: number; max: number };

export interface ParsedImport {
  rows: ImportRowRequest[];
  /** Encabezados que no son de la plantilla: se ignoran (aviso, no error). */
  unknownColumns: string[];
  problem: FileProblem | null;
}

/** Marca que la plantilla añade a los encabezados obligatorios (`email *`). */
export const REQUIRED_MARK = '*';

/**
 * Encabezado comparable: minúsculas, sin acentos, espacios y guiones como `_`. Ignora la marca de
 * obligatoria (`email *`), así que valen tanto la plantilla marcada como encabezados escritos a mano.
 */
export function normalizeHeader(raw: unknown): string {
  return String(raw ?? '')
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .replace(/\*+/g, '')
    .trim()
    .toLowerCase()
    .replace(/[\s-]+/g, '_');
}

function fold(raw: string): string {
  return raw.normalize('NFD').replace(/\p{M}/gu, '').trim().toLowerCase().replace(/\s+/g, ' ');
}

/** Nombre del rol en español → código (`Colaborador` → `EMPLOYEE`), además del código mismo. */
const ROLE_BY_LABEL: Record<string, string> = Object.fromEntries(
  Object.entries(ROLE_LABELS).map(([code, label]) => [fold(label), code]),
);

/**
 * La columna `roles` admite códigos (o sus nombres en español) separados por `|`. También se aceptan
 * `,` y `;`, que es lo que escribe quien no leyó la plantilla, siempre que la celda vaya entre comillas.
 */
export function parseRoles(raw: string): string[] {
  return raw
    .split(/[|,;]/)
    .map((r) => r.trim())
    .filter((r) => r.length > 0)
    .map((r) => ROLE_BY_LABEL[fold(r)] ?? r.toUpperCase());
}

const pad = (n: number) => String(n).padStart(2, '0');

/**
 * Fecha a `AAAA-MM-DD`. Una celda de fecha de Excel llega como número de serie; un texto
 * `DD/MM/AAAA` (lo que escribe Excel en español al guardar como CSV) se convierte; cualquier otra
 * cosa se envía tal cual y el servidor la rechaza con su fila y columna.
 */
export function normalizeDate(value: unknown): string {
  if (typeof value === 'number' && Number.isFinite(value)) {
    const d = XLSX.SSF.parse_date_code(value);
    if (d) return `${d.y}-${pad(d.m)}-${pad(d.d)}`;
  }
  const text = cellText(value);
  const dmy = /^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$/.exec(text);
  return dmy ? `${dmy[3]}-${pad(Number(dmy[2]))}-${pad(Number(dmy[1]))}` : text;
}

function cellText(value: unknown): string {
  if (value === null || value === undefined) return '';
  return String(value).trim();
}

/** Separador de un CSV según su primera línea: el que más aparece entre `,`, `;` y tabulador. */
export function detectDelimiter(text: string): string {
  const firstLine = text.split(/\r?\n/, 1)[0] ?? '';
  const count = (sep: string) => firstLine.split(sep).length - 1;
  return [';', '\t'].reduce((best, sep) => (count(sep) > count(best) ? sep : best), ',');
}

/** Lee el archivo elegido (`.xlsx` o `.csv`) y lo convierte en filas para el servidor. */
export async function readImportFile(file: File): Promise<ParsedImport> {
  const name = file.name.toLowerCase();
  const isCsv = name.endsWith('.csv');
  if (!isCsv && !name.endsWith('.xlsx')) return fail({ code: 'UNSUPPORTED_FILE' });
  if (file.size > MAX_IMPORT_FILE_BYTES) return fail({ code: 'FILE_TOO_LARGE', maxMb: MAX_IMPORT_FILE_BYTES / 1024 / 1024 });

  let matrix: unknown[][];
  try {
    const buffer = await file.arrayBuffer();
    matrix = isCsv ? csvMatrix(buffer) : xlsxMatrix(buffer);
  } catch {
    return fail({ code: 'UNREADABLE_FILE' });
  }
  return parseMatrix(matrix);
}

function fail(problem: FileProblem): ParsedImport {
  return { rows: [], unknownColumns: [], problem };
}

function xlsxMatrix(buffer: ArrayBuffer): unknown[][] {
  const book = XLSX.read(buffer, { type: 'array' });
  const sheet = book.Sheets[book.SheetNames[0]];
  return sheet ? XLSX.utils.sheet_to_json<unknown[]>(sheet, { header: 1, raw: true, defval: '', blankrows: true }) : [];
}

/**
 * CSV en UTF-8 (con o sin BOM). Se decodifica aquí y no en SheetJS, que leería los bytes con otra
 * página de códigos y rompería acentos y eñes; `raw` evita que convierta `00123` en número.
 */
function csvMatrix(buffer: ArrayBuffer): unknown[][] {
  const text = new TextDecoder('utf-8').decode(buffer).replace(/^﻿/, '');
  const book = XLSX.read(text, { type: 'string', raw: true, FS: detectDelimiter(text) });
  const sheet = book.Sheets[book.SheetNames[0]];
  return sheet ? XLSX.utils.sheet_to_json<unknown[]>(sheet, { header: 1, raw: true, defval: '', blankrows: true }) : [];
}

/** Convierte la matriz (fila 0 = encabezados) en filas; exportada para las pruebas. */
export function parseMatrix(matrix: unknown[][]): ParsedImport {
  const headerRow = matrix[0] ?? [];
  const headers = headerRow.map(normalizeHeader);
  if (headers.every((h) => !h)) return fail({ code: 'NO_HEADER' });

  const known = new Map(IMPORT_COLUMNS.map((c) => [c.header, c]));
  const duplicated = [...new Set(headers.filter((h, i) => h && headers.indexOf(h) !== i))];
  if (duplicated.length) return fail({ code: 'DUPLICATE_COLUMNS', columns: duplicated });
  const missing = IMPORT_COLUMNS.filter((c) => c.required && !headers.includes(c.header)).map((c) => c.header);
  if (missing.length) return fail({ code: 'MISSING_COLUMNS', columns: missing });
  const unknownColumns = headers.filter((h) => h && !known.has(h));

  const rows: ImportRowRequest[] = [];
  for (let i = 1; i < matrix.length; i++) {
    const cells = matrix[i] ?? [];
    if (cells.every((c) => cellText(c) === '')) continue;
    const row: ImportRowRequest = { row: i + 1, roles: [] };
    headers.forEach((header, col) => {
      const def = known.get(header);
      if (!def) return;
      const value = cells[col];
      if (def.field === 'roles') {
        row.roles = parseRoles(cellText(value));
        return;
      }
      const text = def.date ? normalizeDate(value) : cellText(value);
      if (text) row[def.field] = text;
    });
    rows.push(row);
  }
  if (!rows.length) return { rows, unknownColumns, problem: { code: 'EMPTY_FILE' } };
  if (rows.length > MAX_IMPORT_ROWS) {
    return { rows: [], unknownColumns, problem: { code: 'TOO_MANY_ROWS', rows: rows.length, max: MAX_IMPORT_ROWS } };
  }
  return { rows, unknownColumns, problem: null };
}

// --- Archivos que se descargan -------------------------------------------------------------------

/** Valores válidos del tenant para la hoja «Catálogos» de la plantilla. */
export interface TemplateCatalogs {
  roles: { code: string; label: string }[];
  genders: { code: string; label: string }[];
  shifts: { scheduleCode: string; scheduleName: string; shiftName: string }[];
  workSites: { code: string; name: string }[];
}

const t = (key: string, fallback: string, params?: Record<string, unknown>) => translateOr(key, fallback, params);

function stamp(): string {
  return new Date().toISOString().slice(0, 10);
}

/** Encabezado tal como sale en la plantilla: los obligatorios llevan `*`. */
export function templateHeader(c: ColumnDef): string {
  return c.required ? `${c.header} ${REQUIRED_MARK}` : c.header;
}

function templateMatrix(): string[][] {
  return [IMPORT_COLUMNS.map(templateHeader), IMPORT_COLUMNS.map((c) => c.example)];
}

/** Filas con formato de texto en las columnas `text` de la plantilla (la de ejemplo incluida). */
const TEXT_FORMAT_ROWS = MAX_IMPORT_ROWS;

function requirementLabel(c: ColumnDef): string {
  return c.required ? t('userImport.sheet.requiredAlways', 'Sí') : t('userImport.sheet.optional', 'No');
}

function headerNote(c: ColumnDef): string {
  return c.required ? t('userImport.headerNote.required', 'OBLIGATORIA.') : t('userImport.headerNote.optional', 'Opcional.');
}

/** `EMPLOYEE (Colaborador), SUPERVISOR (Supervisor)…` para las notas de las columnas con lista. */
function valuesText(items: { code: string; label: string }[]): string {
  return items.map((i) => (i.label && i.label !== i.code ? `${i.code} (${i.label})` : i.code)).join(', ');
}

/** Columnas de la hoja «Usuarios» con lista desplegable, y de qué columna de «Catálogos» sale. */
function catalogLists(catalogs: TemplateCatalogs): { header: string; catalogCol: number; items: { code: string; label: string }[] }[] {
  return [
    { header: 'roles', catalogCol: 0, items: catalogs.roles },
    { header: 'genero', catalogCol: 3, items: catalogs.genders },
  ];
}

/** Valores válidos de la columna, para su nota; vacío si la columna no tiene lista. */
function columnValues(c: ColumnDef, catalogs: TemplateCatalogs): string {
  const list = catalogLists(catalogs).find((l) => l.header === c.header);
  return list?.items.length ? `${t('userImport.headerNote.values', 'Valores:')} ${valuesText(list.items)}.` : '';
}

/**
 * Hoja «Usuarios» de la plantilla: encabezados con `*` en los obligatorios, una nota en cada
 * encabezado con su regla, y las columnas de códigos y teléfonos como texto para que Excel conserve
 * los ceros a la izquierda. SheetJS (edición comunitaria) no escribe colores, por eso la marca es
 * el asterisco y la nota.
 */
function usersSheet(catalogs: TemplateCatalogs): XLSX.WorkSheet {
  const sheet = XLSX.utils.aoa_to_sheet(templateMatrix());
  IMPORT_COLUMNS.forEach((c, col) => {
    const head = sheet[XLSX.utils.encode_cell({ r: 0, c: col })] as XLSX.CellObject;
    const help = t(`userImport.columnHelp.${c.header}`, '');
    const note = [headerNote(c), help, columnValues(c, catalogs)].filter(Boolean).join(' ');
    head.c = [{ a: 'Nexus', t: note }];
    head.c.hidden = true;
    if (!c.text) return;
    for (let r = 1; r <= TEXT_FORMAT_ROWS; r++) {
      const ref = XLSX.utils.encode_cell({ r, c: col });
      const cell = (sheet[ref] as XLSX.CellObject | undefined) ?? { t: 's', v: '' };
      sheet[ref] = { ...cell, t: 's', v: String(cell.v ?? ''), z: '@' };
    }
  });
  sheet['!ref'] = XLSX.utils.encode_range({ s: { r: 0, c: 0 }, e: { r: TEXT_FORMAT_ROWS, c: IMPORT_COLUMNS.length - 1 } });
  sheet['!cols'] = IMPORT_COLUMNS.map((c) => ({ wch: Math.max(templateHeader(c).length, c.example.length) + 2 }));
  return sheet;
}

/** Libro de la plantilla `.xlsx`; separado de la descarga para poder probarlo. */
export function buildXlsxTemplate(catalogs: TemplateCatalogs): XLSX.WorkBook {
  const book = XLSX.utils.book_new();
  XLSX.utils.book_append_sheet(book, usersSheet(catalogs), t('userImport.sheet.users', 'Usuarios'));

  const help: string[][] = [[t('userImport.sheet.column', 'Columna'), t('userImport.sheet.required', 'Obligatoria'),
    t('userImport.sheet.description', 'Descripción')]];
  for (const c of IMPORT_COLUMNS) {
    help.push([templateHeader(c), requirementLabel(c), t(`userImport.columnHelp.${c.header}`, '')]);
  }
  help.push([], [t('userImport.sheet.legendTitle', 'Cómo llenar'), '', t('userImport.sheet.legendRequired',
    'Las columnas con * son obligatorias; las demás son opcionales y pueden quedar vacías.')],
  ['', '', t('userImport.sheet.legendLists', 'En roles y genero elija de la lista desplegable (los valores están en la hoja Catálogos). Para varios roles escríbalos separados por |, p. ej. EMPLOYEE|SUPERVISOR.')],
  ['', '', t('userImport.sheet.legendHeaders', 'No cambie los nombres de los encabezados (el * puede quedarse o quitarse).')],
  ['', '', t('userImport.sheet.legendExample', 'Borre la fila de ejemplo antes de cargar el archivo; si no, se creará ese usuario.')]);
  const helpSheet = XLSX.utils.aoa_to_sheet(help);
  helpSheet['!cols'] = [{ wch: 30 }, { wch: 12 }, { wch: 90 }];
  XLSX.utils.book_append_sheet(book, helpSheet, t('userImport.sheet.instructions', 'Instrucciones'));

  const catalog: string[][] = [[
    t('userImport.sheet.roleCode', 'roles'), t('userImport.sheet.roleName', 'Rol'), '',
    t('userImport.sheet.genderCode', 'genero'), t('userImport.sheet.genderName', 'Género'), '',
    'codigo_horario', t('userImport.sheet.scheduleName', 'Horario'), 'turno', '',
    'codigo_centro', t('userImport.sheet.siteName', 'Centro de trabajo'),
  ]];
  const height = Math.max(catalogs.roles.length, catalogs.genders.length, catalogs.shifts.length, catalogs.workSites.length);
  for (let i = 0; i < height; i++) {
    const r = catalogs.roles[i];
    const g = catalogs.genders[i];
    const s = catalogs.shifts[i];
    const w = catalogs.workSites[i];
    catalog.push([r?.code ?? '', r?.label ?? '', '', g?.code ?? '', g?.label ?? '', '',
      s?.scheduleCode ?? '', s?.scheduleName ?? '', s?.shiftName ?? '', '', w?.code ?? '', w?.name ?? '']);
  }
  const catalogSheet = XLSX.utils.aoa_to_sheet(catalog);
  catalogSheet['!cols'] = [{ wch: 16 }, { wch: 26 }, { wch: 2 }, { wch: 14 }, { wch: 20 }, { wch: 2 },
    { wch: 16 }, { wch: 26 }, { wch: 20 }, { wch: 2 }, { wch: 16 }, { wch: 30 }];
  XLSX.utils.book_append_sheet(book, catalogSheet, t('userImport.sheet.catalogs', 'Catálogos'));
  return book;
}

const escapeXml = (v: string) =>
  v.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

/** Elementos que en el XML de una hoja van DESPUÉS de `dataValidations` (orden del esquema OOXML). */
const AFTER_DATA_VALIDATIONS =
  /<(hyperlinks|printOptions|pageMargins|pageSetup|headerFooter|rowBreaks|colBreaks|customProperties|cellWatches|ignoredErrors|smartTags|drawing|legacyDrawing|legacyDrawingHF|picture|oleObjects|controls|webPublishItems|tableParts|extLst)[\s>/]/;

/**
 * Listas desplegables de `roles` y `genero` en la hoja «Usuarios», tomadas de la hoja «Catálogos».
 * SheetJS (edición comunitaria) no escribe validaciones de datos, así que se insertan en el XML del
 * libro ya generado. Son de tipo aviso: no impiden escribir varios roles (`EMPLOYEE|SUPERVISOR`) ni
 * los nombres en español, que el servidor también acepta.
 */
function withDropdowns(bytes: Uint8Array, catalogs: TemplateCatalogs, catalogSheet: string): Uint8Array {
  const rules = catalogLists(catalogs)
    .filter((l) => l.items.length)
    .map((l) => {
      const col = XLSX.utils.encode_col(IMPORT_COLUMNS.findIndex((c) => c.header === l.header));
      const src = XLSX.utils.encode_col(l.catalogCol);
      const source = `'${catalogSheet.replace(/'/g, "''")}'!$${src}$2:$${src}$${l.items.length + 1}`;
      const prompt = valuesText(l.items).slice(0, 255);
      return `<dataValidation type="list" errorStyle="warning" allowBlank="1" showInputMessage="1" showErrorMessage="1"`
        + ` promptTitle="${escapeXml(l.header)}" prompt="${escapeXml(prompt)}" sqref="${col}2:${col}${MAX_IMPORT_ROWS + 1}">`
        + `<formula1>${escapeXml(source)}</formula1></dataValidation>`;
    });
  if (!rules.length) return bytes;
  const files = unzipSync(bytes);
  const path = 'xl/worksheets/sheet1.xml';
  const xml = strFromU8(files[path]);
  const block = `<dataValidations count="${rules.length}">${rules.join('')}</dataValidations>`;
  const at = xml.search(AFTER_DATA_VALIDATIONS);
  const pos = at >= 0 ? at : xml.lastIndexOf('</worksheet>');
  files[path] = strToU8(xml.slice(0, pos) + block + xml.slice(pos));
  return zipSync(files);
}

/** Bytes de la plantilla `.xlsx`, con las listas desplegables. */
export function buildXlsxTemplateBytes(catalogs: TemplateCatalogs): Uint8Array {
  const book = buildXlsxTemplate(catalogs);
  const bytes = new Uint8Array(XLSX.write(book, { type: 'array', bookType: 'xlsx' }) as ArrayBuffer);
  return withDropdowns(bytes, catalogs, book.SheetNames[2]);
}

/** Plantilla `.xlsx`: hoja de usuarios (encabezados + ejemplo), instrucciones y catálogos del tenant. */
export function downloadXlsxTemplate(catalogs: TemplateCatalogs): void {
  downloadBlob(
    new Blob([buildXlsxTemplateBytes(catalogs)], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }),
    `${t('userImport.templateFile', 'plantilla-usuarios')}.xlsx`,
  );
}

/** Plantilla `.csv` (UTF-8 con BOM para que Excel respete los acentos): encabezados + ejemplo. */
export function downloadCsvTemplate(): void {
  const csv = XLSX.utils.sheet_to_csv(XLSX.utils.aoa_to_sheet(templateMatrix()));
  downloadText(`﻿${csv}`, `${t('userImport.templateFile', 'plantilla-usuarios')}.csv`, 'text/csv;charset=utf-8');
}

/**
 * Archivo de resultados con las contraseñas temporales. Es la ÚNICA copia en claro: el servidor solo
 * guarda el hash, así que si se pierde habrá que restablecerlas una por una.
 */
export function downloadImportResults(created: ImportedUser[]): void {
  const rows: (string | number)[][] = [
    ['fila', 'email', 'numero_empleado', 'nombre', 'apellidos', 'roles', 'password_temporal'],
    ...created.map((u) => [u.row, u.email, u.employeeCode ?? '', u.firstName, u.lastName, u.roles.join('|'),
      u.temporaryPassword]),
  ];
  const sheet = XLSX.utils.aoa_to_sheet(rows);
  sheet['!cols'] = [{ wch: 6 }, { wch: 34 }, { wch: 16 }, { wch: 18 }, { wch: 24 }, { wch: 22 }, { wch: 20 }];
  const book = XLSX.utils.book_new();
  XLSX.utils.book_append_sheet(book, sheet, t('userImport.sheet.results', 'Resultados'));
  XLSX.writeFile(book, `${t('userImport.resultsFile', 'resultado-importacion')}-${stamp()}.xlsx`);
}

function downloadText(content: string, fileName: string, type: string): void {
  downloadBlob(new Blob([content], { type }), fileName);
}

function downloadBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  a.click();
  URL.revokeObjectURL(url);
}
