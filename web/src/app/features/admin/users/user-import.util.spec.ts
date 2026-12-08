import { strFromU8, unzipSync } from 'fflate';
import * as XLSX from 'xlsx';

import {
  IMPORT_COLUMNS,
  MAX_IMPORT_ROWS,
  buildXlsxTemplate,
  buildXlsxTemplateBytes,
  detectDelimiter,
  normalizeDate,
  normalizeHeader,
  parseMatrix,
  parseRoles,
  readImportFile,
} from './user-import.util';

describe('user-import.util', () => {
  const HEAD = ['email', 'nombre', 'apellidos', 'roles'];

  it('normaliza encabezados escritos a mano', () => {
    expect(normalizeHeader(' Número Empleado ')).toBe('numero_empleado');
    expect(normalizeHeader('Fecha-Ingreso')).toBe('fecha_ingreso');
    expect(normalizeHeader('EMAIL')).toBe('email');
    expect(normalizeHeader('email *')).toBe('email');
    expect(normalizeHeader(' Apellidos* ')).toBe('apellidos');
  });

  it('lee roles por código o por nombre, con varios separadores', () => {
    expect(parseRoles('EMPLOYEE|supervisor')).toEqual(['EMPLOYEE', 'SUPERVISOR']);
    expect(parseRoles('Colaborador, Auditor')).toEqual(['EMPLOYEE', 'AUDITOR']);
    expect(parseRoles(' ; ')).toEqual([]);
  });

  it('convierte fechas de Excel y DD/MM/AAAA a ISO', () => {
    expect(normalizeDate(46357)).toBe('2026-12-01');
    expect(normalizeDate('1/5/1990')).toBe('1990-05-01');
    expect(normalizeDate('2026-01-15')).toBe('2026-01-15');
    expect(normalizeDate('mañana')).toBe('mañana');
  });

  it('detecta el separador del CSV', () => {
    expect(detectDelimiter('email;nombre;apellidos;roles\na;b;c;d')).toBe(';');
    expect(detectDelimiter('email,nombre,apellidos,roles')).toBe(',');
    expect(detectDelimiter('email\tnombre\tapellidos')).toBe('\t');
  });

  it('convierte filas, numera como en el archivo y salta las vacías', () => {
    const parsed = parseMatrix([
      [...HEAD, 'numero_empleado', 'genero', 'extra'],
      ['ana@demo.com', 'Ana', 'López', 'EMPLOYEE', 123, 'F', 'x'],
      ['', '', '', '', '', '', ''],
      ['luis@demo.com', ' Luis ', 'Gómez', 'Supervisor|Colaborador', '', '', ''],
    ]);

    expect(parsed.problem).toBeNull();
    expect(parsed.unknownColumns).toEqual(['extra']);
    expect(parsed.rows.length).toBe(2);
    expect(parsed.rows[0]).toEqual(jasmine.objectContaining({ row: 2, email: 'ana@demo.com', employeeCode: '123', gender: 'F' }));
    expect(parsed.rows[1]).toEqual(jasmine.objectContaining({ row: 4, firstName: 'Luis', roles: ['SUPERVISOR', 'EMPLOYEE'] }));
    expect(parsed.rows[1].employeeCode).toBeUndefined();
  });

  it('rechaza archivos sin columnas obligatorias, con columnas repetidas o vacíos', () => {
    expect(parseMatrix([['email', 'nombre']]).problem).toEqual({ code: 'MISSING_COLUMNS', columns: ['apellidos', 'roles'] });
    expect(parseMatrix([[...HEAD, 'Email']]).problem).toEqual({ code: 'DUPLICATE_COLUMNS', columns: ['email'] });
    expect(parseMatrix([HEAD]).problem).toEqual({ code: 'EMPTY_FILE' });
    expect(parseMatrix([]).problem).toEqual({ code: 'NO_HEADER' });
  });

  it('limita el número de filas', () => {
    const rows = Array.from({ length: MAX_IMPORT_ROWS + 1 }, (_, i) => [`u${i}@demo.com`, 'N', 'A', 'EMPLOYEE']);
    expect(parseMatrix([HEAD, ...rows]).problem?.code).toBe('TOO_MANY_ROWS');
  });

  it('lee un CSV UTF-8 con BOM, punto y coma y acentos', async () => {
    const csv = '﻿email;nombre;apellidos;roles;numero_empleado\nana@demo.com;Ana;Núñez;EMPLOYEE;00123\n';
    const parsed = await readImportFile(new File([csv], 'usuarios.csv', { type: 'text/csv' }));

    expect(parsed.problem).toBeNull();
    expect(parsed.rows[0]).toEqual(jasmine.objectContaining({ lastName: 'Núñez', employeeCode: '00123' }));
  });

  it('lee la primera hoja de un XLSX', async () => {
    const book = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(book, XLSX.utils.aoa_to_sheet([HEAD, ['ana@demo.com', 'Ana', 'Pérez', 'EMPLOYEE']]), 'Usuarios');
    const bytes = XLSX.write(book, { type: 'array', bookType: 'xlsx' }) as ArrayBuffer;
    const parsed = await readImportFile(new File([bytes], 'usuarios.xlsx'));

    expect(parsed.rows.length).toBe(1);
    expect(parsed.rows[0].lastName).toBe('Pérez');
  });

  it('rechaza otros formatos', async () => {
    const parsed = await readImportFile(new File(['x'], 'usuarios.xls'));
    expect(parsed.problem).toEqual({ code: 'UNSUPPORTED_FILE' });
  });

  describe('plantilla xlsx', () => {
    const catalogs = { roles: [], genders: [], shifts: [], workSites: [] };
    const sheetOf = () => buildXlsxTemplate(catalogs).Sheets[buildXlsxTemplate(catalogs).SheetNames[0]];
    const headerCell = (header: string) =>
      sheetOf()[XLSX.utils.encode_cell({ r: 0, c: IMPORT_COLUMNS.findIndex((c) => c.header === header) })] as XLSX.CellObject;

    it('marca con * solo los encabezados obligatorios y deja una nota en cada uno', () => {
      expect(headerCell('email').v).toBe('email *');
      expect(headerCell('roles').v).toBe('roles *');
      expect(headerCell('telefono').v).toBe('telefono');
      expect(headerCell('email').c?.[0].t).toContain('OBLIGATORIA');
      expect(headerCell('turno').c?.[0].t).toContain('Opcional');
      expect(headerCell('direccion').c?.[0].t).toContain('Opcional');
    });

    it('deja como texto las columnas de códigos y teléfonos', () => {
      const col = IMPORT_COLUMNS.findIndex((c) => c.header === 'codigo_centro');
      const cell = sheetOf()[XLSX.utils.encode_cell({ r: 5, c: col })] as XLSX.CellObject;
      expect(cell.z).toBe('@');
    });

    it('la plantilla descargada se vuelve a leer: solo la fila de ejemplo', async () => {
      const bytes = XLSX.write(buildXlsxTemplate(catalogs), { type: 'array', bookType: 'xlsx' }) as ArrayBuffer;
      const parsed = await readImportFile(new File([bytes], 'plantilla-usuarios.xlsx'));

      expect(parsed.problem).toBeNull();
      expect(parsed.unknownColumns).toEqual([]);
      expect(parsed.rows.length).toBe(1);
      expect(parsed.rows[0]).toEqual(jasmine.objectContaining({ email: 'ana.lopez@empresa.com', employeeCode: 'EMP-0001', roles: ['EMPLOYEE'] }));
    });

    it('deja como opcionales las columnas de turno', () => {
      for (const h of ['contacto_emergencia_nombre', 'codigo_horario', 'turno', 'codigo_centro', 'turno_desde', 'turno_hasta']) {
        expect(headerCell(h).v).toBe(h);
        expect(headerCell(h).c?.[0].t).toContain('Opcional');
      }
    });

    describe('con catálogos', () => {
      const full = {
        roles: [{ code: 'EMPLOYEE', label: 'Colaborador' }, { code: 'SUPERVISOR', label: 'Supervisor' }],
        genders: [{ code: 'FEMALE', label: 'Femenino' }, { code: 'MALE', label: 'Masculino' }],
        shifts: [],
        workSites: [],
      };
      const sheetXml = () => strFromU8(unzipSync(buildXlsxTemplateBytes(full))['xl/worksheets/sheet1.xml']);

      it('la nota de roles y genero lista los valores válidos', () => {
        const book = buildXlsxTemplate(full);
        const cell = (h: string) =>
          book.Sheets[book.SheetNames[0]][XLSX.utils.encode_cell({ r: 0, c: IMPORT_COLUMNS.findIndex((c) => c.header === h) })] as XLSX.CellObject;
        expect(cell('roles').c?.[0].t).toContain('EMPLOYEE (Colaborador), SUPERVISOR (Supervisor)');
        expect(cell('genero').c?.[0].t).toContain('FEMALE (Femenino), MALE (Masculino)');
      });

      it('añade listas desplegables de roles y genero tomadas de Catálogos', () => {
        const xml = sheetXml();
        expect(xml).toContain(`sqref="E2:E${MAX_IMPORT_ROWS + 1}"`);
        expect(xml).toContain(`sqref="I2:I${MAX_IMPORT_ROWS + 1}"`);
        expect(xml).toMatch(/<formula1>'Cat.logos'!\$A\$2:\$A\$3<\/formula1>/);
        expect(xml).toMatch(/<formula1>'Cat.logos'!\$D\$2:\$D\$3<\/formula1>/);
        expect(xml.indexOf('<dataValidations')).toBeLessThan(xml.indexOf('<legacyDrawing'));
      });

      it('el archivo con listas se vuelve a leer igual', async () => {
        const parsed = await readImportFile(new File([buildXlsxTemplateBytes(full)], 'plantilla-usuarios.xlsx'));
        expect(parsed.problem).toBeNull();
        expect(parsed.rows.length).toBe(1);
        expect(parsed.rows[0].roles).toEqual(['EMPLOYEE']);
      });
    });
  });
});
