/**
 * Código sin traducción conocida → texto legible (`NEW_REASON` → «New reason»), para que la
 * pantalla nunca muestre el código en MAYÚSCULAS_CON_GUION.
 */
export function humanizeCode(code: string): string {
  const text = code.toLowerCase().replace(/_+/g, ' ').trim();
  return text.charAt(0).toUpperCase() + text.slice(1);
}
