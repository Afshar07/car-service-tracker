/** Compact release-note bullets; never render external Markdown as HTML. */
export function summarizeReleaseNotes(markdown: string): string[] {
  let inFence = false;
  return markdown.split(/\r?\n/)
    .filter(line => {
      if (/^\s*```/.test(line)) { inFence = !inFence; return false; }
      return !inFence;
    })
    .map(line => line.trim())
    .filter(line => line && !/^#|^---|^\x60\x60\x60|^!\[|^\*\*Full Changelog/i.test(line))
    .map(line => line.replace(/^[-*+]\s+|^\d+\.\s+/, "")
      .replace(/\[([^\]]+)\]\([^)]*\)/g, "$1")
      .replace(/[*_`]/g, "").trim())
    .filter(line => line && !/^full changelog|^https?:\/\//i.test(line))
    .slice(0, 6)
    .map(line => line.length > 200 ? line.slice(0, 197) + "…" : line);
}
