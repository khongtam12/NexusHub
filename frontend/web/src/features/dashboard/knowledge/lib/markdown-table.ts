export type MarkdownTable = {
  header: string[];
  rows: string[][];
  dividers: string[];
};

type Selection = { start: number; end: number };

export type TableTarget = {
  source: string;
  range: Selection;
  selection: Selection;
  table?: MarkdownTable;
};

export function emptyTable(): MarkdownTable {
  return { header: ["", ""], rows: [["", ""]], dividers: ["---", "---"] };
}

function cells(line: string): string[] {
  return line.trim().slice(1, -1).split(/(?<!\\)\|/u)
    .map((cell) => cell.trim().replace(/\\\|/gu, "|"));
}

export function locateTable(source: string, selection: Selection): TableTarget | null {
  let offset = 0;
  let fence: string | undefined;
  const lines = source.split("\n").map((raw) => {
    const text = raw.replace(/\r$/u, "");
    const marker = text.trimStart().match(/^(?:`{3,}|~{3,})/u)?.[0];
    const inCode = Boolean(fence || marker);
    if (marker) {
      if (!fence) fence = marker;
      else if (marker.startsWith(fence) && text.trim() === marker) fence = undefined;
    }
    const line = { start: offset, end: offset + text.length, text, inCode };
    offset += raw.length + 1;
    return line;
  });
  let index = lines.length - 1;
  while (index > 0 && lines[index].start > selection.end) index--;
  const line = lines[index];
  if (!line || line.inCode) return null;

  const pipeRow = (i: number) => {
    const candidate = lines[i];
    return candidate && !candidate.inCode && /^\s*\|.*(?<!\\)\|\s*$/u.test(candidate.text);
  };
  let last = index;
  if (pipeRow(index)) {
    let first = index;
    while (pipeRow(first - 1)) first--;
    while (pipeRow(last + 1)) last++;
    const [header, dividers, ...rows] = lines.slice(first, last + 1).map((row) => cells(row.text));
    if (selection.start >= lines[first].start && dividers?.length === header.length
      && dividers.every((cell) => /^:?-{3,}:?$/u.test(cell))
      && rows.every((row) => row.length === header.length)) {
      return {
        source, selection, range: { start: lines[first].start, end: lines[last].end },
        table: { header, rows, dividers },
      };
    }
  }
  const position = !line.text.trim() || (last === index && !pipeRow(index) && selection.end === line.start)
    ? line.start : lines[last].end;
  return { source, selection, range: { start: position, end: position } };
}

export function applyTable(target: TableTarget, table: MarkdownTable) {
  const { source, range, table: existing } = target;
  const newline = source.includes("\r\n") ? "\r\n" : "\n";
  const escape = (cell: string) => cell.trim().replace(/[\r\n]+/gu, " ")
    .replace(/\\?\|/gu, "\\|");
  const row = (values: string[]) => `| ${values.map(escape).join(" | ")} |`;
  const markdown = [table.header, table.dividers, ...table.rows].map(row).join(newline);
  const before = source.slice(0, range.start);
  const after = source.slice(range.end);
  // Keep existing line breaks and add only the ones needed to isolate the table.
  const left = existing || !before || /\n[\t ]*\r?\n$/u.test(before) ? ""
    : before.endsWith("\n") ? newline : newline.repeat(2);
  const right = existing || /^\r?\n[\t ]*\r?\n/u.test(after) ? ""
    : /^\r?\n/u.test(after) ? newline : newline.repeat(2);
  return {
    body: before + left + markdown + right + after,
    caret: before.length + left.length + markdown.length + right.length,
  };
}
