import MarkdownIt from 'markdown-it'

type MdToken = ReturnType<InstanceType<typeof MarkdownIt>['parse']>[number]
type DocxModule = typeof import('docx')
type DocxChild =
  | InstanceType<DocxModule['Paragraph']>
  | InstanceType<DocxModule['Table']>
type DocxRun =
  | InstanceType<DocxModule['TextRun']>
  | InstanceType<DocxModule['ExternalHyperlink']>

const markdown = new MarkdownIt({ breaks: true, linkify: true, html: false })

function inlineText(children: MdToken[] | null | undefined): string {
  if (!children) {
    return ''
  }
  return children
    .map((token) => (token.type === 'softbreak' || token.type === 'hardbreak' ? ' ' : token.content))
    .join('')
    .trim()
}

function safeFileName(name: string, fallback: string): string {
  const cleaned = name
    .replace(/[\\/:*?"<>|\r\n]/g, ' ')
    .replace(/[，。、：；！？…—·（）《》【】"'“”‘’]/g, ' ')
    .replace(/[`*_~#>[\]]/g, '')
    .replace(/\s+/g, ' ')
    .trim()
    .replace(/^[-.、]+|[-.、]+$/g, '')
    .slice(0, 30)
    .trim()
  return cleaned || fallback
}

function deriveTitle(content: string, fallback: string): string {
  const tokens = markdown.parse(content ?? '', {})
  const headingIndex = tokens.findIndex((token) => token.type === 'heading_open')
  if (headingIndex >= 0) {
    const text = inlineText(tokens[headingIndex + 1]?.children)
    if (text) {
      return text
    }
  }
  const firstLine = (content ?? '')
    .split('\n')
    .map((line) =>
      line
        .replace(/^#{1,6}\s*/, '')
        .replace(/^\d+[.、]\s*/, '')
        .replace(/[*_`~>[\]]/g, '')
        .replace(/[（(][^）)]*[）)]\s*$/, '')
        .trim(),
    )
    .find(Boolean)
  return firstLine || fallback
}

function downloadBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export function hasMarkdownTable(content: string): boolean {
  return markdown.parse(content ?? '', {}).some((token) => token.type === 'table_open')
}

function collectTables(content: string): string[][][] {
  const tokens = markdown.parse(content ?? '', {})
  const tables: string[][][] = []
  let table: string[][] | null = null
  let row: string[] | null = null
  let cell: MdToken[] | null = null
  for (const token of tokens) {
    switch (token.type) {
      case 'table_open':
        table = []
        break
      case 'table_close':
        if (table) {
          tables.push(table)
        }
        table = null
        break
      case 'tr_open':
        row = []
        break
      case 'tr_close':
        if (row && table) {
          table.push(row)
        }
        row = null
        break
      case 'th_open':
      case 'td_open':
        cell = []
        break
      case 'th_close':
      case 'td_close':
        if (cell && row) {
          row.push(inlineText(cell))
        }
        cell = null
        break
      case 'inline':
        if (cell && token.children) {
          cell.push(...token.children)
        }
        break
    }
  }
  return tables
}

function buildInlineRuns(
  docx: DocxModule,
  children: MdToken[] | null | undefined,
  inherited?: { bold?: boolean; italics?: boolean; color?: string },
): DocxRun[] {
  const runs: DocxRun[] = []
  if (!children) {
    return runs
  }
  let bold = Boolean(inherited?.bold)
  let italics = Boolean(inherited?.italics)
  let strike = false
  let linkHref: string | null = null
  let linkLabel = ''
  let linkBold = false

  const pushRun = (text: string, options?: { code?: boolean; break?: boolean }) => {
    if (!text && !options?.break) {
      return
    }
    if (linkHref !== null) {
      linkLabel += text
      return
    }
    runs.push(
      new docx.TextRun({
        text,
        bold,
        italics,
        strike,
        color: inherited?.color,
        font: options?.code ? 'Consolas' : 'Microsoft YaHei',
        size: options?.code ? 20 : undefined,
        shading: options?.code ? { fill: 'EEF1F7' } : undefined,
        break: options?.break ? 1 : undefined,
      }),
    )
  }

  for (const token of children) {
    switch (token.type) {
      case 'text':
        pushRun(token.content)
        break
      case 'code_inline':
        pushRun(token.content, { code: true })
        break
      case 'strong_open':
        bold = true
        break
      case 'strong_close':
        bold = Boolean(inherited?.bold)
        break
      case 'em_open':
        italics = true
        break
      case 'em_close':
        italics = Boolean(inherited?.italics)
        break
      case 's_open':
        strike = true
        break
      case 's_close':
        strike = false
        break
      case 'link_open': {
        const href = token.attrGet('href')
        linkHref = href == null ? '' : String(href)
        linkLabel = ''
        linkBold = bold
        break
      }
      case 'link_close':
        if (linkHref) {
          runs.push(
            new docx.ExternalHyperlink({
              link: linkHref,
              children: [
                new docx.TextRun({
                  text: linkLabel || linkHref,
                  bold: linkBold,
                  color: '4F6BFB',
                  underline: {},
                  font: 'Microsoft YaHei',
                }),
              ],
            }),
          )
        }
        linkHref = null
        linkLabel = ''
        break
      case 'softbreak':
        pushRun(' ')
        break
      case 'hardbreak':
        pushRun('', { break: true })
        break
    }
  }
  return runs
}

function buildTable(docx: DocxModule, tokens: MdToken[], start: number): { table: DocxChild; end: number } {
  const rows: InstanceType<DocxModule['TableRow']>[] = []
  let cells: InstanceType<DocxModule['TableCell']>[] = []
  let cellTokens: MdToken[] = []
  let headerRow = false
  let j = start + 1
  while (j < tokens.length && tokens[j].type !== 'table_close') {
    const token = tokens[j]
    if (token.type === 'thead_open') {
      headerRow = true
    } else if (token.type === 'tr_open') {
      cells = []
    } else if (token.type === 'th_open' || token.type === 'td_open') {
      cellTokens = []
    } else if (token.type === 'inline' && token.children) {
      cellTokens.push(...token.children)
    } else if (token.type === 'th_close' || token.type === 'td_close') {
      cells.push(
        new docx.TableCell({
          children: [
            new docx.Paragraph({
              spacing: { after: 0 },
              children: buildInlineRuns(docx, cellTokens, { bold: token.type === 'th_close' }),
            }),
          ],
        }),
      )
    } else if (token.type === 'tr_close') {
      rows.push(new docx.TableRow({ children: cells, tableHeader: headerRow }))
      headerRow = false
    }
    j++
  }
  const border = { style: docx.BorderStyle.SINGLE, size: 4, color: 'D9DEE8' }
  const table = new docx.Table({
    rows,
    width: { size: 100, type: docx.WidthType.PERCENTAGE },
    borders: {
      top: border,
      bottom: border,
      left: border,
      right: border,
      insideHorizontal: border,
      insideVertical: border,
    },
  })
  return { table, end: j }
}

function buildChildren(docx: DocxModule, tokens: MdToken[]): DocxChild[] {
  const children: DocxChild[] = []
  const listStack: { ordered: boolean; counter: number }[] = []
  let pendingItem: { level: number; ordered: boolean; number: number } | null = null
  let quoteDepth = 0
  const headingLevels = [
    docx.HeadingLevel.HEADING_1,
    docx.HeadingLevel.HEADING_2,
    docx.HeadingLevel.HEADING_3,
    docx.HeadingLevel.HEADING_4,
  ]

  let i = 0
  while (i < tokens.length) {
    const token = tokens[i]
    switch (token.type) {
      case 'heading_open': {
        const level = Math.min(Math.max(Number(token.tag.slice(1)), 1), 4)
        const inline = tokens[i + 1]
        children.push(
          new docx.Paragraph({
            heading: headingLevels[level - 1],
            spacing: { before: 240, after: 120 },
            children: buildInlineRuns(docx, inline?.children),
          }),
        )
        i += 3
        break
      }
      case 'paragraph_open': {
        const inline = tokens[i + 1]
        const quoted = quoteDepth > 0
        const prefix = pendingItem?.ordered ? `${pendingItem.number}. ` : ''
        const runs: DocxRun[] = prefix && !quoted
          ? [new docx.TextRun({ text: prefix, font: 'Microsoft YaHei' }), ...buildInlineRuns(docx, inline?.children)]
          : buildInlineRuns(docx, inline?.children, quoted ? { italics: true, color: '5D6678' } : undefined)
        children.push(
          new docx.Paragraph({
            children: runs,
            indent: pendingItem ? { left: 360 * (pendingItem.level + 1) } : quoted ? { left: 360 } : undefined,
            spacing: { after: 160 },
            border: quoted
              ? { left: { style: docx.BorderStyle.SINGLE, size: 12, color: 'C7D2FE', space: 8 } }
              : undefined,
          }),
        )
        pendingItem = null
        i += 3
        break
      }
      case 'bullet_list_open':
        listStack.push({ ordered: false, counter: 0 })
        i++
        break
      case 'ordered_list_open':
        listStack.push({ ordered: true, counter: 0 })
        i++
        break
      case 'bullet_list_close':
      case 'ordered_list_close':
        listStack.pop()
        i++
        break
      case 'list_item_open': {
        const top = listStack[listStack.length - 1]
        if (top) {
          top.counter += 1
          pendingItem = { level: listStack.length - 1, ordered: top.ordered, number: top.counter }
        }
        i++
        break
      }
      case 'blockquote_open':
        quoteDepth++
        i++
        break
      case 'blockquote_close':
        quoteDepth--
        i++
        break
      case 'fence':
      case 'code_block': {
        const lines = token.content.replace(/\n$/, '').split('\n')
        children.push(
          new docx.Paragraph({
            shading: { fill: 'F3F4F6' },
            spacing: { before: 80, after: 160 },
            children: lines.map(
              (line, index) =>
                new docx.TextRun({
                  text: line || ' ',
                  font: 'Consolas',
                  size: 20,
                  break: index > 0 ? 1 : undefined,
                }),
            ),
          }),
        )
        i++
        break
      }
      case 'table_open': {
        const { table, end } = buildTable(docx, tokens, i)
        children.push(table)
        i = end + 1
        break
      }
      case 'hr':
        children.push(
          new docx.Paragraph({
            spacing: { after: 160 },
            border: { bottom: { style: docx.BorderStyle.SINGLE, size: 6, color: 'D9DEE8', space: 1 } },
          }),
        )
        i++
        break
      default:
        i++
    }
  }
  if (!children.length) {
    children.push(
      new docx.Paragraph({
        children: [new docx.TextRun({ text: deriveTitle(tokens.map((t) => t.content).join(''), '无内容'), font: 'Microsoft YaHei' })],
      }),
    )
  }
  return children
}

export async function exportMarkdownToDocx(content: string, title?: string) {
  const docx = await import('docx')
  const tokens = markdown.parse(content ?? '', {})
  const document = new docx.Document({
    styles: {
      default: {
        document: {
          run: { font: 'Microsoft YaHei', size: 22 },
          paragraph: { spacing: { line: 320 } },
        },
      },
    },
    sections: [{ children: buildChildren(docx, tokens) }],
  })
  const blob = await docx.Packer.toBlob(document)
  const name = safeFileName(title ?? deriveTitle(content, 'AI 回复'), 'AI 回复')
  downloadBlob(blob, `${name}.docx`)
}

export async function exportMarkdownTablesToXlsx(content: string, title?: string) {
  const tables = collectTables(content)
  if (!tables.length) {
    throw new Error('NO_TABLE')
  }
  const XLSX = await import('xlsx-js-style')
  const workbook = XLSX.utils.book_new()
  const border = { style: 'thin', color: { rgb: 'D0D5E3' } }
  const borderStyle = { top: border, bottom: border, left: border, right: border }
  const headerStyle = {
    font: { bold: true, color: { rgb: '1F2937' }, sz: 11 },
    fill: { patternType: 'solid', fgColor: { rgb: 'F3F5FB' } },
    alignment: { horizontal: 'center', vertical: 'center' },
    border: borderStyle,
  }
  const bodyStyle = {
    font: { color: { rgb: '334155' }, sz: 11 },
    alignment: { vertical: 'center' },
    border: borderStyle,
  }
  type StyledCell = { t?: string; v?: unknown; s?: unknown }
  tables.forEach((rows, index) => {
    const sheet = XLSX.utils.aoa_to_sheet(rows)
    const cells = sheet as unknown as Record<string, StyledCell>
    const columnCount = rows.reduce((max, row) => Math.max(max, row.length), 0)
    sheet['!cols'] = Array.from({ length: columnCount }, (_, column) => {
      const maxLength = rows.reduce((max, row) => Math.max(max, String(row[column] ?? '').length), 0)
      return { wch: Math.min(Math.max(maxLength * 2 + 2, 10), 60) }
    })
    sheet['!rows'] = rows.map((_, rowIndex) => ({ hpt: rowIndex === 0 ? 24 : 20 }))
    for (let r = 0; r < rows.length; r++) {
      for (let c = 0; c < columnCount; c++) {
        const address = XLSX.utils.encode_cell({ r, c })
        let cell = cells[address]
        if (!cell) {
          cell = { t: 's', v: '' }
          cells[address] = cell
        }
        cell.s = r === 0 ? headerStyle : bodyStyle
      }
    }
    XLSX.utils.book_append_sheet(workbook, sheet, `表格${index + 1}`)
  })
  const name = safeFileName(title ?? deriveTitle(content, 'AI 导出'), 'AI 导出')
  XLSX.writeFile(workbook, `${name}.xlsx`)
}

export interface ExportFileInfo {
  type: 'word' | 'excel'
  name: string
}

const EXPORT_MARKER = /`?\[\[export:(word|excel):\s*([^\[\]\r\n]{1,80}?)\s*\]\]`?/gi

export function extractExportDirective(content: string): { file?: ExportFileInfo; cleanContent: string } {
  let file: ExportFileInfo | undefined
  const cleanContent = (content ?? '')
    .replace(EXPORT_MARKER, (_match: string, type: string, name: string) => {
      const cleaned = name.replace(/[`*_"'“”‘’]/g, '').trim()
      file = {
        type: type.toLowerCase() === 'word' ? 'word' : 'excel',
        name: cleaned || 'AI 导出',
      }
      return ''
    })
    .replace(/\n{3,}/g, '\n\n')
    .trim()
  return { file, cleanContent }
}

export function deriveExportName(content: string, fallback = 'AI 导出'): string {
  return safeFileName(deriveTitle(content, fallback), fallback)
}

export function detectRequestedFormat(text: string): 'word' | 'excel' | null {
  if (!/(导出|下载|生成文件|输出文件|做成文件|存成)/.test(text)) {
    return null
  }
  if (/(excel|xlsx|电子表格|表格)/i.test(text)) {
    return 'excel'
  }
  if (/(word|docx|文档)/i.test(text)) {
    return 'word'
  }
  return null
}