#!/usr/bin/env python3
"""Writes the synthetic example workbook that ships with the releases.

Usage: python3 scripts/make-example-workbook.py docs/examples/workbook-example.xlsx

Standard library only. Every name, amount and description is invented. The output is
deterministic: fixed zip entry dates and fixed document properties, so two runs give
identical bytes. Cached values are computed here in integer cents, so formula cells
carry the value Excel would compute.
"""
import datetime as dt
import sys
import zipfile
from xml.sax.saxutils import escape

EPOCH = dt.date(1899, 12, 30)  # Excel 1900 date system
ZIP_DATE = (1980, 1, 1, 0, 0, 0)
NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
XML_HEAD = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n'

# Styles (cellXfs index): 0 plain, 1 bold, 2 date, 3 euro, 4 bold euro.
PLAIN, BOLD, DATE, EURO, BOLD_EURO = 0, 1, 2, 3, 4

# Titoli sheet: purchases (row, date, ticker, invested cents, quantity) and sales (row, date, ticker, proceeds cents, quantity).
PURCHASE_HEADER_ROW = 3
PURCHASES = [
    (4, dt.date(2025, 3, 10), "ETFA", 100000, 10),
    (5, dt.date(2025, 9, 15), "ETFB", 50000, 5),
    (6, dt.date(2026, 3, 5), "ETFB", 30000, 3),
]
SALE_HEADER_ROW = 9
SALES = [
    (10, dt.date(2026, 5, 25), "ETFA", 60000, 5),
]
# Kraken sheet (crypto exchange ledger): header row, rows (row, date or None, movement, euros cents, coin quantity text or None).
KRAKEN_HEADER_ROW = 3
KRAKEN_ROWS = [
    (4, dt.date(2025, 3, 3), "Deposito", 100000, None),
    (5, None, "Alphacoin", -40000, "0.02"),
    (6, dt.date(2025, 3, 10), "Betacoin", -30000, "1.5"),
    (7, None, "Alphacoin", -20000, "0.01"),
    (8, dt.date(2025, 6, 2), "Alphacoin", 36000, "-0.015"),
    (9, dt.date(2026, 1, 15), "Deposito", 50000, None),
    (10, dt.date(2026, 1, 20), "Gammacoin", -25000, "12.5"),
    (11, dt.date(2026, 2, 5), "Betacoin", 33000, "-1.5"),
]
KRAKEN_TOTAL_ROW = 14
KRAKEN_CASH_CENTS = 104000  # sum of the Importo cells above, in cents
PURCHASE_BY_ROW = {row: (date, ticker, cents) for row, date, ticker, cents, _ in PURCHASES}
SALE_BY_ROW = {row: (date, ticker, cents) for row, date, ticker, cents, _ in SALES}


def link_buy(row):
    """Bank cell that is the formula -Titoli!E<row>; cached value is minus the invested amount."""
    return ("-Titoli!E%d" % row, -PURCHASE_BY_ROW[row][2])


def link_sell(row):
    """Bank cell that is the formula Titoli!D<row>; cached value is the sale proceeds."""
    return ("Titoli!D%d" % row, SALE_BY_ROW[row][2])


def d(y, m, day):
    return dt.date(y, m, day)


# A cell is (column, cents, description) or (column, (formula, cents), description).
# Each entry is (date, [cells]). Entries are in date order within the year.
ENTRIES_2025 = [
    (d(2025, 1, 10), [("B", -82000, "affitto")]),
    (d(2025, 1, 27), [("B", 150000, "stipendio")]),
    (d(2025, 1, 31), [("B", -6240, "supermercato")]),
    (d(2025, 2, 2), [("D", -1850, "pizzeria")]),
    (d(2025, 2, 5), [("B", -9500, "ristorante carta di credito")]),
    (d(2025, 2, 12), [("B", -4000, "supermercato carta di credito")]),
    (d(2025, 2, 27), [("B", 150000, "stipendio")]),
    (d(2025, 3, 1), [("B", -5800, "benzina")]),
    (d(2025, 3, 5), [("B", -50000, "giroconto"), ("F", 50000, "giroconto")]),
    (d(2025, 3, 10), [("B", link_buy(4), "acquisto ETFA")]),
    (d(2025, 3, 15), [("B", -10000, "prelievo"), ("D", 10000, "prelievo")]),
    (d(2025, 3, 27), [("B", 150000, "stipendio")]),
    (d(2025, 4, 2), [("B", -82000, "affitto")]),
    (d(2025, 4, 4), [("D", -1200, "farmacia")]),
    (d(2025, 4, 8), [("B", -3000, "palestra")]),
    (d(2025, 4, 15), [("B", -7420, "bolletta luce")]),
    (d(2025, 4, 27), [("B", 150000, "stipendio")]),
    (d(2025, 5, 20), [("D", 5000, "regalo ricevuto")]),
    (d(2025, 6, 30), [("F", -1200, "canone conto")]),
    (d(2025, 9, 15), [("B", link_buy(5), "acquisto ETFB")]),
    (d(2025, 11, 18), [("B", 3000, "rimborso ristorante carta di credito")]),
    (d(2025, 12, 27), [("B", 150000, "stipendio")]),
]

ENTRIES_2026 = [
    (d(2026, 1, 10), [("B", -82000, "affitto")]),
    (d(2026, 1, 27), [("B", 150000, "stipendio")]),
    (d(2026, 2, 3), [("D", -2200, "ristorante")]),
    (d(2026, 2, 8), [("B", -8800, "ristorante carta di credito")]),
    (d(2026, 2, 14), [("B", -5200, "farmacia carta di credito")]),
    (d(2026, 2, 27), [("B", 150000, "stipendio")]),
    (d(2026, 3, 5), [("B", link_buy(6), "acquisto ETFB")]),
    (d(2026, 3, 12), [("B", -6000, "benzina")]),
    (d(2026, 3, 20), [("B", -10000, "prelievo"), ("D", 10000, "prelievo")]),
    (d(2026, 3, 27), [("B", 150000, "stipendio")]),
    (d(2026, 4, 2), [("B", -82000, "affitto")]),
    (d(2026, 4, 3), [("B", 20000, "giroconto"), ("F", -20000, "giroconto")]),
    (d(2026, 4, 8), [("B", -3000, "palestra")]),
    (d(2026, 4, 15), [("B", -7800, "bolletta gas")]),
    (d(2026, 4, 27), [("B", 150000, "stipendio")]),
    (d(2026, 5, 10), [("D", -1500, "supermercato")]),
    (d(2026, 5, 25), [("B", link_sell(10), "vendita ETFA")]),
    (d(2026, 6, 5), [("D", 3000, "regalo ricevuto")]),
    (d(2026, 6, 30), [("F", -1200, "canone conto")]),
    (d(2026, 7, 27), [("B", 150000, "stipendio")]),
    (d(2026, 8, 8), [("B", 8000, "ripetizioni")]),
    (d(2026, 9, 12), [("D", -1400, "cinema")]),
    (d(2026, 10, 27), [("B", 150000, "stipendio")]),
]


def serial(day):
    return (day - EPOCH).days


def money(cents):
    """Exact decimal text of a cent amount, without float: 6240 -> '62.4', -82000 -> '-820'."""
    sign = "-" if cents < 0 else ""
    whole, frac = divmod(abs(cents), 100)
    text = str(whole) if frac == 0 else ("%d.%02d" % (whole, frac)).rstrip("0")
    return sign + text


class SharedStrings:
    def __init__(self):
        self.items = []
        self.index = {}

    def get(self, text):
        if text not in self.index:
            self.index[text] = len(self.items)
            self.items.append(text)
        return self.index[text]

    def xml(self):
        body = "".join("<si><t>%s</t></si>" % escape(t) for t in self.items)
        return (XML_HEAD + '<sst xmlns="%s" count="%d" uniqueCount="%d">%s</sst>'
                % (NS, len(self.items), len(self.items), body))


class Sheet:
    """Collects cells row by row and renders the worksheet XML."""

    def __init__(self, name, sst, widths):
        self.name = name
        self.sst = sst
        self.widths = widths
        self.rows = {}  # row number -> list of cell xml strings (in column order)

    def _add(self, row, col, xml):
        self.rows.setdefault(row, []).append((col, xml))

    def text(self, row, col, text, style=PLAIN):
        self._add(row, col, '<c r="%s%d" s="%d" t="s"><v>%d</v></c>' % (col, row, style, self.sst.get(text)))

    def number(self, row, col, cents_or_int, style, scale=True):
        value = money(cents_or_int) if scale else str(cents_or_int)
        self._add(row, col, '<c r="%s%d" s="%d"><v>%s</v></c>' % (col, row, style, value))

    def date(self, row, col, day, style=DATE):
        self._add(row, col, '<c r="%s%d" s="%d"><v>%d</v></c>' % (col, row, style, serial(day)))

    def formula(self, row, col, formula, cents, style=EURO):
        self._add(row, col, '<c r="%s%d" s="%d"><f>%s</f><v>%s</v></c>'
                  % (col, row, style, escape(formula), money(cents)))

    def xml(self):
        cols = "".join('<col min="%d" max="%d" width="%s" customWidth="1"/>' % (i, i, w)
                       for i, w in enumerate(self.widths, start=1))
        rows = []
        for r in sorted(self.rows):
            cells = sorted(self.rows[r], key=lambda item: (len(item[0]), item[0]))
            rows.append('<row r="%d">%s</row>' % (r, "".join(xml for _, xml in cells)))
        return (XML_HEAD + '<worksheet xmlns="%s" xmlns:r="%s"><cols>%s</cols><sheetData>%s</sheetData></worksheet>'
                % (NS, REL_NS, cols, "".join(rows)))


def build_year(name, sst, entries, opening, opening_formulas=None):
    """Builds a year sheet. opening: column -> cents. opening_formulas: column -> (formula text, cents).
    Returns (sheet xml object, totals row number, totals in cents per column)."""
    sheet = Sheet(name, sst, [12, 16, 30, 14, 30, 18, 30])
    for col, header in (("B", "Conto Corrente"), ("C", "Causale"), ("D", "Contanti"),
                        ("E", "Causale"), ("F", "Libretto Postale"), ("G", "Causale")):
        sheet.text(1, col, header, BOLD)
    year = int(name)
    sheet.date(2, "A", dt.date(year, 1, 1))
    sums = {"B": 0, "D": 0, "F": 0}
    for col in ("B", "D", "F"):
        if opening_formulas and col in opening_formulas:
            formula, cents = opening_formulas[col]
            sheet.formula(2, col, formula, cents)
        else:
            cents = opening[col]
            sheet.number(2, col, cents, EURO)
        sums[col] += cents
    for col in ("C", "E", "G"):
        sheet.text(2, col, "saldo iniziale")

    row = 3
    for day, cells in entries:
        sheet.date(row, "A", day)
        for col, value, description in cells:
            if isinstance(value, tuple):
                formula, cents = value
                sheet.formula(row, col, formula, cents)
            else:
                cents = value
                sheet.number(row, col, cents, EURO)
            sheet.text(row, chr(ord(col) + 1), description)
            sums[col] += cents
        row += 1

    last = row - 1
    totals_row = row
    sheet.text(totals_row, "A", "Totali", BOLD)
    for col in ("B", "D", "F"):
        sheet.formula(totals_row, col, "SUM(%s2:%s%d)" % (col, col, last), sums[col], BOLD_EURO)
    return sheet, totals_row, sums


def kraken_sheet(sst):
    """Crypto exchange ledger: Data, Movimento, Importo (euros, signed), Corrispettivo (coin quantity, signed).
    A blank date takes the date of the row above. Deposits are transfers; other rows are coin trades."""
    sheet = Sheet("Kraken", sst, [18, 12, 14, 14, 16])
    for col, header in (("B", "Data"), ("C", "Movimento"), ("D", "Importo"), ("E", "Corrispettivo")):
        sheet.text(KRAKEN_HEADER_ROW, col, header, BOLD)
    for row, day, movement, cents, quantity in KRAKEN_ROWS:
        if day is not None:
            sheet.date(row, "B", day)
        sheet.text(row, "C", movement)
        sheet.number(row, "D", cents, EURO)
        if quantity is not None:
            sheet.number(row, "E", quantity, PLAIN, scale=False)  # coin quantity, exact decimal text
    sheet.text(KRAKEN_TOTAL_ROW, "A", "Totale disponibile", BOLD)
    sheet.formula(KRAKEN_TOTAL_ROW, "D", "SUM(D%d:D%d)" % (KRAKEN_HEADER_ROW + 1, KRAKEN_TOTAL_ROW - 1),
                  KRAKEN_CASH_CENTS, BOLD_EURO)
    return sheet


def titoli_sheet(sst):
    sheet = Sheet("Titoli", sst, [4, 12, 10, 14, 14, 12])
    for col, header in (("B", "Data"), ("C", "Ticker"), ("D", "Causale"), ("E", "Investito"), ("F", "Quantità")):
        sheet.text(PURCHASE_HEADER_ROW, col, header, BOLD)
    for row, day, ticker, cents, qty in PURCHASES:
        sheet.date(row, "B", day)
        sheet.text(row, "C", ticker)
        sheet.text(row, "D", "acquisto")
        sheet.number(row, "E", cents, EURO)
        sheet.number(row, "F", qty, PLAIN, scale=False)
    sheet.text(8, "B", "Vendite", BOLD)
    for col, header in (("B", "Data"), ("C", "Ticker"), ("D", "Importo"), ("E", "Quantità")):
        sheet.text(SALE_HEADER_ROW, col, header, BOLD)
    for row, day, ticker, cents, qty in SALES:
        sheet.date(row, "B", day)
        sheet.text(row, "C", ticker)
        sheet.number(row, "D", cents, EURO)
        sheet.number(row, "E", qty, PLAIN, scale=False)
    return sheet


def build(path):
    sst = SharedStrings()
    opening_2025 = {"B": 200000, "D": 15000, "F": 100000}
    sheet_2025, totals_2025, sums_2025 = build_year("2025", sst, ENTRIES_2025, opening_2025)
    # The 2026 opening balances point to the 2025 totals row; their cached values are the 2025 totals.
    opening_2026_formulas = {col: ("'2025'!%s%d" % (col, totals_2025), sums_2025[col]) for col in ("B", "D", "F")}
    sheet_2026, _, _ = build_year("2026", sst, ENTRIES_2026, {}, opening_2026_formulas)
    sheets = [sheet_2025, sheet_2026, kraken_sheet(sst), titoli_sheet(sst)]

    core = (XML_HEAD + '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" '
            'xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" '
            'xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">'
            '<dc:title>Example workbook</dc:title><dc:creator>Accounting example</dc:creator>'
            '<cp:lastModifiedBy>Accounting example</cp:lastModifiedBy>'
            '<dcterms:created xsi:type="dcterms:W3CDTF">2026-12-05T00:00:00Z</dcterms:created>'
            '<dcterms:modified xsi:type="dcterms:W3CDTF">2026-12-05T00:00:00Z</dcterms:modified>'
            '</cp:coreProperties>')
    app = (XML_HEAD + '<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties">'
           '<Application>Accounting example script</Application></Properties>')
    content_types = (XML_HEAD + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
                     '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
                     '<Default Extension="xml" ContentType="application/xml"/>'
                     '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
                     + "".join('<Override PartName="/xl/worksheets/sheet%d.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>' % (i + 1)
                               for i in range(len(sheets)))
                     + '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>'
                     '<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>'
                     '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>'
                     '<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>'
                     '</Types>')
    root_rels = (XML_HEAD + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                 '<Relationship Id="rId1" Type="%s/officeDocument" Target="xl/workbook.xml"/>'
                 '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>'
                 '<Relationship Id="rId3" Type="%s/extended-properties" Target="docProps/app.xml"/>'
                 '</Relationships>' % (REL_NS, REL_NS))
    workbook = (XML_HEAD + '<workbook xmlns="%s" xmlns:r="%s"><sheets>%s</sheets>'
                '<calcPr calcId="191029" fullCalcOnLoad="1"/></workbook>'
                % (NS, REL_NS, "".join('<sheet name="%s" sheetId="%d" r:id="rId%d"/>' % (s.name, i + 1, i + 1)
                                       for i, s in enumerate(sheets))))
    workbook_rels = (XML_HEAD + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                     + "".join('<Relationship Id="rId%d" Type="%s/worksheet" Target="worksheets/sheet%d.xml"/>' % (i + 1, REL_NS, i + 1)
                               for i in range(len(sheets)))
                     + '<Relationship Id="rId%d" Type="%s/styles" Target="styles.xml"/>' % (len(sheets) + 1, REL_NS)
                     + '<Relationship Id="rId%d" Type="%s/sharedStrings" Target="sharedStrings.xml"/>' % (len(sheets) + 2, REL_NS)
                     + '</Relationships>')
    styles = (XML_HEAD + '<styleSheet xmlns="%s">'
              '<numFmts count="2"><numFmt numFmtId="164" formatCode="dd/mm/yyyy"/>'
              '<numFmt numFmtId="165" formatCode="#,##0.00 [$€-410];-#,##0.00 [$€-410]"/></numFmts>'
              '<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font>'
              '<font><b/><sz val="11"/><name val="Calibri"/></font></fonts>'
              '<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>'
              '<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>'
              '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>'
              '<cellXfs count="5">'
              '<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>'
              '<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>'
              '<xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>'
              '<xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>'
              '<xf numFmtId="165" fontId="1" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/>'
              '</cellXfs>'
              '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>'
              '</styleSheet>' % NS)

    parts = [
        ("[Content_Types].xml", content_types),
        ("_rels/.rels", root_rels),
        ("docProps/core.xml", core),
        ("docProps/app.xml", app),
        ("xl/workbook.xml", workbook),
        ("xl/_rels/workbook.xml.rels", workbook_rels),
        ("xl/styles.xml", styles),
    ]
    parts += [("xl/worksheets/sheet%d.xml" % (i + 1), s.xml()) for i, s in enumerate(sheets)]
    # Shared strings last: every sheet above has registered its strings.
    parts.append(("xl/sharedStrings.xml", sst.xml()))

    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for name, text in parts:
            info = zipfile.ZipInfo(name, date_time=ZIP_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, text.encode("utf-8"))
    return sums_2025


def main(argv):
    if len(argv) != 2:
        sys.exit("usage: make-example-workbook.py OUTPUT.xlsx")
    sums = build(argv[1])
    print("written %s (2025 totals in cents: %s)" % (argv[1], sums))


if __name__ == "__main__":
    main(sys.argv)
