/** Key of a code block in the highlighting results of the print page. */
export function codeKey(code: string, language: string): string {
  return `${language}\n${code}`;
}
