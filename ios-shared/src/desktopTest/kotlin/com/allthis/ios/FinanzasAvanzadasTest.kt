package com.allthis.ios

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BankCsv
import com.allthis.ios.data.BankFileKind
import com.allthis.ios.data.BankFiles
import com.allthis.ios.data.CsvPreview
import com.allthis.ios.data.FinMath
import com.allthis.ios.data.Format
import com.allthis.ios.data.MoveKind
import com.allthis.ios.data.Movement
import com.allthis.ios.data.Norma43
import com.allthis.ios.data.ProvisionFrom
import com.allthis.ios.data.Provisions
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecEntry
import com.allthis.ios.data.SharedSpend
import com.allthis.ios.data.Store
import com.allthis.ios.data.addFund
import com.allthis.ios.data.addFundEntry
import com.allthis.ios.data.addFundFrom
import com.allthis.ios.data.dismissProvision
import com.allthis.ios.data.importCsv
import com.allthis.ios.data.markShared
import com.allthis.ios.data.nextFundPeriod
import com.allthis.ios.data.rejectBizum
import com.allthis.ios.data.removeShare
import com.allthis.ios.data.restoreProvisions
import com.allthis.ios.data.settleShare
import com.allthis.ios.data.settleShareManually
import com.allthis.ios.data.unsettleShare
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Finanzas avanzadas (hoja de ruta 0.18, puntos 5, 6 y 7): extractos en Excel (.xlsx y .xls) y Norma 43, huchas para los recibos
 * anuales y gastos a medias con Bizum. Todos los datos (personas, cuentas, comercios e importes) son inventados.
 */
class FinanzasAvanzadasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-fin-avanzadas").toFile().path)
        BackupFiles.bytesToPick = null
    }

    private fun abrir(store: Store, start: Screen): Store {
        rule.setContent { AllThisIosApp(store, start) }
        rule.waitForIdle()
        return store
    }

    private fun go(tag: String) = rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(tag)).let { rule.onNodeWithTag(tag) }

    private var n = 0
    private fun mv(cents: Long, date: String, merchant: String = "", income: Boolean = false, category: String = if (income) "Otros" else "Comida",
                   note: String = "", source: String = "", demo: Boolean = false, kind: String = "") =
        Movement("m${n++}", cents, income, category, note, date, n.toLong(), source = source, merchant = merchant, isDemo = demo, kind = kind)

    // ───────────── Norma 43 ─────────────

    private fun num(v: Long, w: Int) = v.toString().padStart(w, '0')
    private fun head(saldo: Long = 100_000, clave: Char = '2') =
        "11" + "1234" + "5678" + "0001236789" + "261101" + "261130" + clave + num(saldo, 14) + "978" + "3" + "PERSONA DE EJEMPLO".padEnd(26) + "   "
    private fun mov(date: String, common: String, debit: Boolean, cents: Long, ref2: String = "") =
        "22" + "    " + "5678" + date + date + common + "000" + (if (debit) '1' else '2') + num(cents, 14) + num(0, 10) + "".padEnd(12) + ref2.padEnd(16).take(16)
    private fun extra(a: String, b: String = "") = "23" + "01" + a.padEnd(38).take(38) + b.padEnd(38).take(38)
    private fun end(nd: Int, sd: Long, nh: Int, sh: Long, saldo: Long) =
        "33" + "1234" + "5678" + "0001236789" + num(nd.toLong(), 5) + num(sd, 14) + num(nh.toLong(), 5) + num(sh, 14) + "2" + num(saldo, 14) + "978" + "    "
    private fun fin(records: Int) = "88" + "9".repeat(18) + num(records.toLong(), 6) + " ".repeat(54)

    private fun norma43(debits: Int = 2): String {
        val recs = listOf(
            head(),
            mov("261103", "12", true, 2_345), extra("COMPRA TARJ. MERCADONA", "BILBAO"),
            mov("261105", "03", true, 5_230), extra("RECIBO LUZ ELECTRICA EJEMPLO"),
            mov("261128", "15", false, 150_000, "NOMINA NOVIEMBRE"),
            mov("261129", "04", false, 3_000), extra("BIZUM DE ANA GARCIA", "CONCEPTO CENA"),
            end(debits, 7_575, 2, 153_000, 100_000 + 153_000 - 7_575),
        )
        return (recs + fin(recs.size)).joinToString("\r\n") + "\r\n"
    }

    @Test fun norma43SeLeeConSusConceptosYSaldo() {
        val t = norma43()
        assertTrue(t.lines().filter { it.isNotEmpty() }.all { it.length == 80 }, "los registros de prueba miden 80")
        assertEquals(BankFileKind.Norma43, BankFiles.textKind(t))
        val r = BankFiles.readText(t)
        assertNull(r.error)
        assertEquals("Norma 43", r.format)
        assertEquals(4, r.rows.size)
        val (a, b, c, d) = r.rows
        assertEquals("2026-11-03", a.date); assertEquals(-2_345L, a.cents); assertEquals("COMPRA TARJ. MERCADONA BILBAO", a.concept)
        assertEquals(-5_230L, b.cents)
        assertEquals(150_000L, c.cents); assertEquals("NOMINA NOVIEMBRE", c.concept)
        assertEquals("BIZUM DE ANA GARCIA CONCEPTO CENA", d.concept); assertEquals(3_000L, d.cents)
        assertTrue(r.notes.first().contains("acabada en 6789"), r.notes.toString())
        assertTrue(r.notes.first().contains(Format.money(245_425)), r.notes.toString())
        assertTrue(r.notes.none { it.startsWith("Ojo") }, r.notes.toString())
        // Categorías por las reglas de siempre.
        val p = BankCsv.preview(r.rows, AppData())
        assertEquals("Comida", p[0].category)
        assertEquals("Nómina", p[2].category)
    }

    @Test fun norma43DaElSaldoFinalParaLaPrevision() {
        val r = BankFiles.readText(norma43())
        // El saldo del registro 33 va en el último movimiento del día más reciente; los demás siguen sin saldo.
        assertEquals("2026-11-29" to 245_425L, BankCsv.finalBalance(r.rows))
        assertEquals(listOf(null, null, null, 245_425L), r.rows.map { it.balance })
        // Con dos cuentas en el archivo no se elige ningún saldo.
        val una = norma43().lines().filter { it.isNotEmpty() && !it.startsWith("88") }
        val dos = una + una
        assertNull(BankCsv.finalBalance(BankFiles.readText((dos + fin(dos.size)).joinToString("\r\n")).rows))
    }

    @Test fun norma43IncompletaAvisaYSinSaltosDeLineaTambienVale() {
        val r = BankFiles.readText(norma43(debits = 3))
        assertTrue(r.notes.any { it.startsWith("Ojo") && it.contains("3 cargos") }, r.notes.toString())
        // Todo en una línea (registros de 80 seguidos), como lo dan algunos bancos.
        val oneLine = norma43().lines().filter { it.isNotEmpty() }.joinToString("")
        assertEquals(4, BankFiles.readText(oneLine).rows.size)
        // Sin el registro 88.
        val cut = norma43().lines().filter { it.isNotEmpty() && !it.startsWith("88") }.joinToString("\n")
        assertTrue(BankFiles.readText(cut).notes.any { it.contains("fin de archivo") })
        // Un CSV normal no se toma por Norma 43.
        assertEquals(BankFileKind.Csv, BankFiles.textKind("Fecha;Concepto;Importe\n01/12/2026;PAN;-1,20\n"))
    }

    @Test fun norma43EnWindows1252ConEñes() {
        val t = norma43().replace("RECIBO LUZ ELECTRICA EJEMPLO", "PEÑA ARTÍSTICA EJEMPLO      ")
        val bytes = t.toByteArray(Charsets.ISO_8859_1)
        assertEquals(BankFileKind.Norma43, BankFiles.kindOf(bytes))
        val r = BankFiles.read(bytes)
        assertEquals("PEÑA ARTÍSTICA EJEMPLO", r.rows[1].concept)
    }

    @Test fun norma43NoRepiteLoYaImportadoYAvisaSiVinoEnOtroFormato() {
        val store = Store()
        // Primero el CSV con el mismo movimiento de la luz (otro texto).
        val csv = BankCsv.parse("Fecha;Concepto;Importe\n05/11/2026;Luz Ejemplo;-52,30\n")
        store.importCsv(BankCsv.preview(csv.rows, store.data.value).map { it to it.category })
        val rows = BankFiles.readText(norma43()).rows
        val p = BankCsv.preview(rows, store.data.value)
        assertEquals(CsvPreview.Status.MAYBE_DUPLICATE, p[1].status)
        assertEquals("¿Ya importado de otro archivo?", p[1].why)
        assertEquals(CsvPreview.Status.NEW, p[0].status)
        // Al importar el Norma 43, lo mismo otra vez sale como «ya estaba».
        store.importCsv(p.filter { it.status == CsvPreview.Status.NEW }.map { it to it.category })
        val again = BankCsv.preview(BankFiles.readText(norma43()).rows, store.data.value)
        assertEquals(3, again.count { it.status == CsvPreview.Status.ALREADY })
    }

    // ───────────── Excel .xlsx ─────────────

    private fun serial(d: LocalDate) = LocalDate(1899, 12, 30).daysUntil(d)

    private fun xlsx(parts: Map<String, String>): ByteArray {
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z -> parts.forEach { (name, text) -> z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() } }
        return bo.toByteArray()
    }

    private fun libro(sheet: String, extraStyles: Boolean = true) = xlsx(mapOf(
        "[Content_Types].xml" to "<?xml version=\"1.0\"?><Types/>",
        "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="r"><sheets><sheet name="Oculta" sheetId="2" state="hidden" r:id="rId2"/><sheet name="Movimientos" sheetId="1" r:id="rId1"/></sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to """<Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Target="/xl/worksheets/sheet2.xml"/></Relationships>""",
        "xl/sharedStrings.xml" to """<sst><si><t>Fecha operación</t></si><si><t>Concepto</t></si><si><t>Importe</t></si><si><r><t>FARMACIA </t></r><r><t>LÓPEZ &amp; HIJOS</t></r><rPh><t>x</t></rPh></si><si><t>05/12/2026</t></si><si><t>Extracto de la cuenta</t></si></sst>""",
        "xl/styles.xml" to if (extraStyles) """<styleSheet><numFmts><numFmt numFmtId="164" formatCode="dd/mm/yyyy;@"/></numFmts><cellStyleXfs><xf numFmtId="14"/></cellStyleXfs><cellXfs><xf numFmtId="0"/><xf numFmtId="14"/><xf numFmtId="164"/><xf numFmtId="4"/></cellXfs></styleSheet>""" else "<styleSheet/>",
        "xl/worksheets/sheet1.xml" to sheet,
        "xl/worksheets/sheet2.xml" to """<worksheet><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>No es esta</t></is></c></row></sheetData></worksheet>""",
    ))

    private fun hoja(): String {
        val d1 = serial(LocalDate(2026, 12, 1)); val d2 = serial(LocalDate(2026, 12, 2)); val d4 = serial(LocalDate(2026, 12, 4))
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
<row r="1"><c r="A1" t="s"><v>5</v></c></row>
<row r="3"><c r="A3" t="s"><v>0</v></c><c r="B3" t="s"><v>1</v></c><c r="D3" t="s"><v>2</v></c></row>
<row r="4"><c r="A4" s="1"><v>$d1</v></c><c r="B4" t="inlineStr"><is><t>COMPRA MERCADONA</t></is></c><c r="D4" s="3"><v>-23.449999999999999</v></c></row>
<row r="5"><c r="A5" s="2"><v>$d2</v></c><c r="B5" t="s"><v>3</v></c><c r="D5"><v>-12.5</v></c></row>
<row r="6"><c r="A6" t="s"><v>4</v></c><c r="B6" t="str"><f>A1</f><v>NOMINA EMPRESA EJEMPLO</v></c><c r="D6"><v>1500</v></c></row>
<row r="7"><c r="A7"><v>$d4</v></c><c r="B7" t="inlineStr"><is><t>SIN FORMATO DE FECHA</t></is></c><c r="D7"><v>-7</v></c></row>
</sheetData></worksheet>"""
    }

    @Test fun excelXlsxPrimeraHojaVisibleConFechasDeSerie() {
        val b = libro(hoja())
        assertEquals(BankFileKind.Xlsx, BankFiles.kindOf(b))
        val r = BankFiles.read(b)
        assertNull(r.error, r.error)
        assertEquals("Excel", r.format)
        assertEquals(listOf("2026-12-01", "2026-12-02", "2026-12-05", "2026-12-04"), r.rows.map { it.date })
        assertEquals(listOf(-2_345L, -1_250L, 150_000L, -700L), r.rows.map { it.cents })
        assertEquals("FARMACIA LÓPEZ & HIJOS", r.rows[1].concept)
        assertEquals("NOMINA EMPRESA EJEMPLO", r.rows[2].concept)
    }

    @Test fun excelConDtdOCorruptoNoSeAbreYAvisa() {
        val trampa = libro("""<?xml version="1.0"?><!DOCTYPE x [<!ENTITY a "aaaa">]><worksheet><sheetData><row r="1"><c t="inlineStr"><is><t>&a;</t></is></c></row></sheetData></worksheet>""")
        val r = BankFiles.read(trampa)
        assertTrue(r.rows.isEmpty())
        assertTrue(r.error!!.contains("DTD"), r.error)
        val roto = libro(hoja()).copyOf(200)
        assertNotNull(BankFiles.read(roto).error)
        assertEquals("El archivo está vacío.", BankFiles.read(ByteArray(0)).error)
    }

    // ───────────── Excel .xls (BIFF8) ─────────────

    private class Bytes { val o = ByteArrayOutputStream()
        fun u8(v: Int) = apply { o.write(v and 0xff) }
        fun u16(v: Int) = apply { u8(v); u8(v shr 8) }
        fun u32(v: Int) = apply { u16(v); u16(v shr 16) }
        fun f64(v: Double) = apply { val l = v.toRawBits(); for (i in 0 until 8) u8((l shr (8 * i)).toInt()) }
        fun raw(b: ByteArray) = apply { o.write(b) }
        fun bytes(): ByteArray = o.toByteArray() }

    private fun rec(type: Int, body: ByteArray) = Bytes().u16(type).u16(body.size).raw(body).bytes()
    private fun str8(s: String) = Bytes().u16(s.length).u8(0).raw(s.toByteArray(charset("windows-1252"))).bytes()

    private fun workbookStream(): ByteArray {
        val bof = { dt: Int -> rec(0x0809, Bytes().u16(0x0600).u16(dt).u16(0).u16(0).u32(0).u32(0).bytes()) }
        val xf = { fmt: Int -> rec(0x00E0, Bytes().u16(0).u16(fmt).raw(ByteArray(16)).bytes()) }
        val sst = rec(0x00FC, Bytes().u32(5).u32(5).raw(str8("Fecha")).raw(str8("Concepto")).raw(str8("Importe")).raw(str8("PEÑA DEPORTIVA"))
            .u16(14).u8(0).raw("Farmacia ".toByteArray()).bytes())
        val cont = rec(0x003C, Bytes().u8(1).raw("Ñandú".toByteArray(Charsets.UTF_16LE)).bytes())
        fun globals(pos: Int) = Bytes().raw(bof(5)).raw(xf(0)).raw(xf(14))
            .raw(rec(0x0085, Bytes().u32(pos).u8(0).u8(0).u8(5).u8(0).raw("Hoja1".toByteArray()).bytes()))
            .raw(sst).raw(cont).raw(rec(0x000A, ByteArray(0))).bytes()
        val g = globals(globals(0).size)
        fun labelSst(r: Int, c: Int, i: Int) = rec(0x00FD, Bytes().u16(r).u16(c).u16(0).u32(i).bytes())
        fun number(r: Int, c: Int, xf: Int, v: Double) = rec(0x0203, Bytes().u16(r).u16(c).u16(xf).f64(v).bytes())
        fun rk(r: Int, c: Int, xf: Int, v: Int) = rec(0x027E, Bytes().u16(r).u16(c).u16(xf).u32(v).bytes())
        val sheet = Bytes().raw(bof(0x10))
            .raw(labelSst(0, 0, 0)).raw(labelSst(0, 1, 1)).raw(labelSst(0, 2, 2))
            .raw(number(1, 0, 1, serial(LocalDate(2026, 12, 1)).toDouble())).raw(labelSst(1, 1, 3)).raw(number(1, 2, 0, -23.45))
            .raw(rk(2, 0, 1, (serial(LocalDate(2026, 12, 2)) shl 2) or 2)).raw(labelSst(2, 1, 4)).raw(rk(2, 2, 0, (-1250 shl 2) or 3))
            .raw(number(3, 0, 1, serial(LocalDate(2026, 12, 3)).toDouble()))
            .raw(rec(0x0204, Bytes().u16(3).u16(1).u16(0).raw(str8("NÓMINA EMPRESA")).bytes()))
            .raw(rec(0x0006, Bytes().u16(3).u16(2).u16(0).f64(1500.0).u16(0).u32(0).u16(0).bytes()))
            .raw(rec(0x000A, ByteArray(0))).bytes()
        return g + sheet
    }

    /** Archivo compuesto (CFB) mínimo: sector 0 = FAT, 1 = directorio, 2… = el flujo (de al menos 4096 bytes, para ir por la FAT). */
    private fun cfb(name: String, stream: ByteArray): ByteArray {
        val sec = 512
        val size = maxOf(stream.size, 4096)
        val nData = (size + sec - 1) / sec
        val out = Bytes()
        out.raw(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())).raw(ByteArray(16))
            .u16(0x3E).u16(3).u16(0xFFFE).u16(9).u16(6).raw(ByteArray(6)).u32(0).u32(1).u32(1).u32(0).u32(4096).u32(-2).u32(0).u32(-2).u32(0)
        out.u32(0); repeat(108) { out.u32(-1) }
        // FAT
        out.u32(-3).u32(-2); for (i in 0 until nData) out.u32(if (i == nData - 1) -2 else 3 + i); repeat(sec / 4 - 2 - nData) { out.u32(-1) }
        // Directorio
        fun dir(n: String, type: Int, start: Int, len: Int) {
            val nm = (n + "\u0000").toByteArray(Charsets.UTF_16LE)
            out.raw(nm.copyOf(64)).u16(nm.size).u8(type).u8(1).u32(-1).u32(-1).u32(-1).raw(ByteArray(16)).u32(0).raw(ByteArray(16)).u32(start).u32(len).u32(0)
        }
        dir("Root Entry", 5, -2, 0); dir(name, 2, 2, size); dir("", 0, -1, 0); dir("", 0, -1, 0)
        out.raw(stream.copyOf(nData * sec))
        return out.bytes()
    }

    @Test fun excelXlsAntiguoConTextosCompartidosYContinuacion() {
        val b = cfb("Workbook", workbookStream())
        assertEquals(BankFileKind.Xls, BankFiles.kindOf(b))
        val r = BankFiles.read(b)
        assertNull(r.error, r.error)
        assertEquals(listOf("2026-12-01", "2026-12-02", "2026-12-03"), r.rows.map { it.date })
        assertEquals(listOf("PEÑA DEPORTIVA", "Farmacia Ñandú", "NÓMINA EMPRESA"), r.rows.map { it.concept })
        assertEquals(listOf(-2_345L, -1_250L, 150_000L), r.rows.map { it.cents })
        // Protegido con contraseña: lo dice claro.
        val locked = BankFiles.read(cfb("EncryptedPackage", ByteArray(5000)))
        assertTrue(locked.error!!.contains("contraseña"), locked.error)
    }

    @Test fun xlsQueEsUnaTablaHtmlYExcelXml2003() {
        val html = "<html><body><table><thead><tr><th>Fecha</th><th>Concepto</th><th>Importe</th></tr></thead>" +
            "<tr><td>01/12/2026</td><td>Óptica &amp; Co</td><td>-12,50&nbsp;&euro;</td></tr><tr><td>02/12/2026</td><td><b>Bizum</b> de Luis</td><td>20,00</td></tr></table></body></html>"
        val r = BankFiles.read(html.toByteArray())
        assertNull(r.error, r.error)
        assertEquals(listOf(-1_250L, 2_000L), r.rows.map { it.cents })
        assertEquals("Óptica & Co", r.rows[0].concept)
        assertEquals("Bizum de Luis", r.rows[1].concept)
        val xml = """<?xml version="1.0"?><Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet"><Worksheet ss:Name="A"><Table>
            <Row><Cell><Data ss:Type="String">Fecha</Data></Cell><Cell><Data ss:Type="String">Concepto</Data></Cell><Cell><Data ss:Type="String">Importe</Data></Cell></Row>
            <Row><Cell><Data ss:Type="DateTime">2026-12-03T00:00:00.000</Data></Cell><Cell ss:Index="3"><Data ss:Type="Number">-4.2</Data></Cell></Row>
            </Table></Worksheet></Workbook>"""
        val x = BankFiles.read(xml.toByteArray())
        assertNull(x.error, x.error)
        assertEquals("2026-12-03", x.rows.single().date)
        assertEquals(-420L, x.rows.single().cents)
    }

    @Test fun importarNorma43DesdeLaPantalla() {
        val store = abrir(Store(), Screen.CsvImport)
        BackupFiles.bytesToPick = norma43().toByteArray(Charsets.ISO_8859_1)
        rule.onNodeWithTag("csv-elegir").performClick()
        rule.waitForIdle()
        val msg = rule.onNodeWithTag("csv-mensaje").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }
        assertTrue(msg.contains("4 movimientos leídos (Norma 43)"), msg)
        assertTrue(msg.contains("saldo final: ${Format.money(245_425)} el ${Format.date("2026-11-29")}"), msg)
        rule.onNodeWithTag("csv-nota-0").assertExists()
        rule.onNodeWithTag("csv-importar").performClick()
        rule.waitForIdle()
        assertEquals(4, store.data.value.movements.size)
        assertTrue(store.data.value.movements.all { it.source.startsWith("csv:") })
    }

    // ───────────── Huchas y recibos anuales ─────────────

    private val dic11 = LocalDate(2026, 12, 11)

    @Test fun detectaElIbiAnualYNoLosRecibosDeCadaMes() {
        val ms = listOf(
            mv(34_000, "2025-03-14", "AYUNTAMIENTO EJEMPLO IBI 2025", category = "Casa"),
            mv(35_200, "2026-03-13", "IBI URBANA 2026 AYTO EJEMPLO", category = "Casa"),
            mv(42_000, "2026-05-20", "MAPFRE SEGURO HOGAR EJEMPLO", category = "Casa"),
            mv(60_000, "2026-06-02", "TIENDA DE TELEVISORES EJEMPLO", category = "Otros"),
            mv(90_000, "2026-04-02", "IBI DE EJEMPLO", demo = true),
        ) + (1..10).map { mv(5_500, "2026-%02d-05".format(it), "LUZ EJEMPLO SA", category = "Casa") }
        val d = AppData(movements = ms)
        val p = Provisions.detect(d, dic11)
        val ibi = p.single { it.key == "k:ibi" }
        assertEquals("IBI", ibi.label)
        assertEquals(35_200L, ibi.cents)
        assertEquals(12, ibi.everyMonths)
        assertEquals(LocalDate(2027, 3, 13), ibi.nextDate)
        assertEquals(3_000L, ibi.monthly, "352 € / 12 = 29,34 → 30 €/mes")
        assertTrue(ibi.why.contains("14 mar 2025") || ibi.why.contains("2025"), ibi.why)
        val seguro = p.single { it.key.startsWith("g:") && it.label.contains("Mapfre", ignoreCase = true) }
        assertTrue(seguro.why.contains("una vez"), seguro.why)
        assertEquals(LocalDate(2027, 5, 20), seguro.nextDate)
        assertTrue(p.none { it.label.contains("Luz", ignoreCase = true) }, "un recibo de cada mes no es una hucha")
        assertTrue(p.none { it.label.contains("Televisores", ignoreCase = true) }, "una compra suelta no es una hucha")
        assertEquals(2, p.size)
    }

    @Test fun losSegurosGuardadosNoSeCuentanDosVeces() {
        val seguro = Rec("ins1", "insurance", "Hogar Ejemplo", status = "Hogar", endDate = "2027-02-01",
            extra = mapOf("aseguradora" to "Aseguradora Ejemplo", "pago" to "Semestral"), entries = listOf(RecEntry("2026-02-01", 30_000)))
        val d = AppData(records = listOf(seguro), movements = listOf(mv(15_000, "2026-08-01", "Prima Hogar Ejemplo", source = "rec:ins1:2026-02-01", category = "Casa"),
            mv(15_000, "2026-02-01", "ASEGURADORA EJEMPLO RECIBO", category = "Casa")))
        val p = Provisions.detect(d, dic11)
        val ins = p.single()
        assertEquals("ins:ins1", ins.key)
        assertEquals(ProvisionFrom.Insurance, ins.from)
        assertEquals(15_000L, ins.cents, "semestral: la mitad de la prima anual")
        assertEquals(6, ins.everyMonths)
        assertEquals(LocalDate(2027, 2, 1), ins.nextDate)
        assertEquals(2_500L, ins.monthly)
    }

    @Test fun huchaCompletaDeLaPropuestaAlPago() {
        val store = Store()
        store.update { it.copy(movements = listOf(mv(34_000, "2025-03-14", "IBI 2025 EJEMPLO"), mv(35_200, "2026-03-13", "IBI 2026 EJEMPLO"))) }
        val p = Provisions.detect(store.data.value, dic11).single()
        // Descartar y recuperar.
        store.dismissProvision(p.key)
        assertTrue(Provisions.detect(store.data.value, dic11).isEmpty())
        store.restoreProvisions()
        val id = store.addFundFrom(Provisions.detect(store.data.value, dic11).single())
        assertTrue(Provisions.detect(store.data.value, dic11).isEmpty(), "ya es hucha: no se vuelve a proponer")
        var f = store.data.value.sinkingFunds.single()
        assertEquals(id, f.id)
        var plan = Provisions.plan(f, dic11)
        assertEquals(3, plan.monthsLeft)
        assertEquals(11_800L, plan.perMonth, "352 € en 3 meses = 117,34 → 118 €/mes")
        store.addFundEntry(id, 5_000, dic11.toString())
        f = store.data.value.sinkingFunds.single()
        plan = Provisions.plan(f, dic11)
        assertEquals(5_000L, plan.saved)
        assertEquals(10_100L, plan.perMonth)
        assertTrue(store.data.value.movements.size == 2, "apartar no crea movimientos")
        // Llega el pago del año siguiente: se propone empezar el siguiente periodo (no se hace solo).
        val pago = mv(36_100, "2027-03-10", "IBI 2027 EJEMPLO")
        store.update { it.copy(movements = it.movements + pago) }
        val later = LocalDate(2027, 3, 15)
        assertEquals(pago.id, Provisions.charged(store.data.value, f, later)?.id)
        assertEquals("2027-03-13", store.data.value.sinkingFunds.single().dueDate)
        store.nextFundPeriod(id, pago.cents)
        f = store.data.value.sinkingFunds.single()
        assertEquals("2028-03-13", f.dueDate)
        assertEquals(36_100L, f.targetCents)
        assertEquals(0L, Provisions.saved(f))
        assertEquals(1, f.entries.size, "los apuntes de antes se conservan")
    }

    @Test fun huchaAManoYRedondeos() {
        assertEquals(0L, Provisions.perMonth(0, 12))
        assertEquals(100L, Provisions.perMonth(1, 12))
        assertEquals(4_200L, Provisions.perMonth(50_000, 12))
        assertEquals(1, Provisions.monthsUntil(dic11, LocalDate(2026, 12, 30)))
        assertEquals(1, Provisions.monthsUntil(dic11, LocalDate(2027, 1, 5)))
        val store = Store()
        val id = store.addFund("Reyes", 30_000, "2027-01-05", 12)
        val f = store.data.value.sinkingFunds.single { it.id == id }
        assertEquals(30_000L, Provisions.plan(f, dic11).perMonth)
        assertEquals(2_500L, Provisions.plan(f, dic11).steady)
        assertEquals(30_000L, Provisions.monthlyTotal(store.data.value, dic11))
    }

    @Test fun pantallaDeHuchas() {
        val today = Format.today()
        val store = Store()
        store.update { it.copy(movements = listOf(
            mv(34_000, today.plus(-600, DateTimeUnit.DAY).toString(), "IBI EJEMPLO"),
            mv(35_200, today.plus(-235, DateTimeUnit.DAY).toString(), "IBI EJEMPLO"))) }
        abrir(store, Screen.SinkingFunds)
        go("hucha-crear-k:ibi").performClick()
        rule.waitForIdle()
        val f = store.data.value.sinkingFunds.single()
        go("hucha-apartar-${f.id}").performClick()
        rule.waitForIdle()
        assertEquals(1, store.data.value.sinkingFunds.single().entries.size)
        go("hucha-nueva-nombre").performTextInput("Vuelta al cole")
        go("hucha-nueva-importe").performTextInput("250")
        go("hucha-nueva-crear").performClick()
        rule.waitForIdle()
        assertEquals(25_000L, store.data.value.sinkingFunds.single { it.label == "Vuelta al cole" }.targetCents)
    }

    // ───────────── A medias y Bizum ─────────────

    private fun cena() = mv(6_000, "2026-11-28", "RESTAURANTE EJEMPLO", category = "Comida")
    private fun bizum(cents: Long, date: String, text: String, demo: Boolean = false) = mv(cents, date, text, income = true, category = "Regalos", demo = demo)

    @Test fun bizumDeLaPersonaSeProponeYSoloSeMarcaAlConfirmar() {
        val store = Store()
        val e = cena()
        val ana = bizum(3_000, "2026-11-29", "BIZUM DE ANA GARCIA LOPEZ CONCEPTO CENA")
        val luis = bizum(3_000, "2026-11-30", "BIZUM DE LUIS EJEMPLO")
        val mucho = bizum(4_500, "2026-11-30", "BIZUM DE ANA GARCIA")
        val antes = bizum(3_000, "2026-11-20", "BIZUM DE ANA GARCIA")
        store.update { it.copy(movements = listOf(e, ana, luis, mucho, antes)) }
        val sid = store.markShared(e.id, "Ana García", SharedSpend.equalShare(e.cents, 1))!!
        val p = SharedSpend.proposals(store.data.value)
        assertEquals(1, p.size)
        assertEquals(ana.id, p.single().bizum.id)
        assertFalse(p.single().noName)
        // Nada ha cambiado solo.
        assertFalse(store.data.value.sharedExpenses.single().settled)
        assertEquals("", store.data.value.movements.first { it.id == ana.id }.kind)
        val before = FinMath.totals(store.data.value.movements, LocalDate(2026, 11, 1), LocalDate(2026, 11, 30))
        store.settleShare(sid, ana.id)
        val d = store.data.value
        assertEquals(ana.id, d.sharedExpenses.single().settledBy)
        val b = d.movements.first { it.id == ana.id }
        assertEquals(MoveKind.REFUND, b.kind)
        assertEquals("Comida", b.category)
        val after = FinMath.totals(d.movements, LocalDate(2026, 11, 1), LocalDate(2026, 11, 30))
        assertEquals(before.income - 3_000, after.income)
        assertEquals(before.netExpenses - 3_000, after.netExpenses)
        assertTrue(SharedSpend.proposals(d).isEmpty())
        // Deshacer lo deja como estaba.
        store.unsettleShare(sid)
        val u = store.data.value
        assertFalse(u.sharedExpenses.single().settled)
        assertEquals("", u.movements.first { it.id == ana.id }.kind)
        assertEquals("Regalos", u.movements.first { it.id == ana.id }.category)
        // «No es esto»: no vuelve a salir esa pareja.
        store.rejectBizum(sid, ana.id)
        assertTrue(SharedSpend.proposals(store.data.value).isEmpty())
    }

    @Test fun bizumSinNombreSoloSiHayUnGastoQueEncaje() {
        val store = Store()
        val e1 = cena(); val e2 = mv(4_000, "2026-11-25", "CINE EJEMPLO", category = "Ocio")
        val anon = bizum(2_000, "2026-11-29", "BIZUM RECIBIDO")
        store.update { it.copy(movements = listOf(e1, e2, anon)) }
        store.markShared(e1.id, "Marta", 3_000)
        store.markShared(e2.id, "Pablo", 2_000)
        val p = SharedSpend.proposals(store.data.value).single()
        assertTrue(p.noName)
        assertEquals("Pablo", p.share.person)
        // Con dos gastos de 20 € pendientes ya no se sabe de quién es: no se propone.
        val e3 = mv(4_000, "2026-11-26", "BOLERA EJEMPLO", category = "Ocio")
        store.update { it.copy(movements = it.movements + e3) }
        store.markShared(e3.id, "Iker", 2_000)
        assertTrue(SharedSpend.proposals(store.data.value).isEmpty())
    }

    @Test fun losDeEjemploNoSeMezclanYQuitarDeshace() {
        val store = Store()
        val e = cena()
        val demo = bizum(3_000, "2026-11-29", "BIZUM DE ANA", demo = true)
        val real = bizum(3_000, "2026-12-01", "Bizum de Ana")
        store.update { it.copy(movements = listOf(e, demo)) }
        val sid = store.markShared(e.id, "Ana", 3_000)!!
        assertTrue(SharedSpend.proposals(store.data.value).isEmpty(), "un Bizum de ejemplo no devuelve un gasto real")
        store.update { it.copy(movements = it.movements + real) }
        assertEquals(real.id, SharedSpend.proposals(store.data.value).single().bizum.id)
        assertEquals(3_000L, SharedSpend.owedTotal(store.data.value))
        store.settleShare(sid, real.id)
        assertEquals(0L, SharedSpend.owedTotal(store.data.value))
        store.removeShare(sid)
        assertTrue(store.data.value.sharedExpenses.isEmpty())
        assertEquals("", store.data.value.movements.first { it.id == real.id }.kind, "quitar la marca devuelve el Bizum a ingreso")
        // A mano: no toca movimientos.
        val s2 = store.markShared(e.id, "Ana", 3_000)!!
        store.settleShareManually(s2)
        assertEquals(SharedSpend.manual, store.data.value.sharedExpenses.single().settledBy)
        assertNull(store.markShared(real.id, "Ana", 100), "un ingreso no se marca a medias")
        assertEquals(2_000L, SharedSpend.equalShare(6_000, 2))
    }

    @Test fun pantallaAMediasYConfirmarElBizum() {
        val today = Format.today()
        val store = Store()
        val e = mv(5_000, today.plus(-3, DateTimeUnit.DAY).toString(), "PIZZERIA EJEMPLO", category = "Comida")
        val b = bizum(2_500, today.plus(-1, DateTimeUnit.DAY).toString(), "BIZUM DE NORA EJEMPLO")
        store.update { it.copy(movements = listOf(e, b)) }
        abrir(store, Screen.SharedSpend)
        go("medias-gasto-${e.id}").performClick()
        rule.waitForIdle()
        go("medias-persona-${e.id}").performTextInput("Nora")
        go("medias-guardar-${e.id}").performClick()
        rule.waitForIdle()
        val s = store.data.value.sharedExpenses.single()
        assertEquals(2_500L, s.owedCents)
        go("bizum-si-${s.id}").performClick()
        rule.waitForIdle()
        assertEquals(b.id, store.data.value.sharedExpenses.single().settledBy)
        go("medias-deshacer-${s.id}").performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.sharedExpenses.single().settled)
    }

    // ───────────── Copias ─────────────

    @Test fun lasHuchasYLosGastosAMediasSeJuntanAlRestaurar() {
        val local = AppData(sinkingFunds = listOf(com.allthis.ios.data.SinkingFund("a", "IBI", 35_200, "2027-03-13")))
        val backup = AppData(sinkingFunds = listOf(com.allthis.ios.data.SinkingFund("b", "Reyes", 30_000, "2027-01-05")),
            sharedExpenses = listOf(com.allthis.ios.data.SharedExpense("s", "m1", "Ana", 1_000)), bizumRejected = listOf("s|m2"))
        val r = com.allthis.ios.data.BackupMerge.fill(local, backup).data
        assertEquals(setOf("a", "b"), r.sinkingFunds.map { it.id }.toSet())
        assertEquals("Ana", r.sharedExpenses.single().person)
        assertEquals(listOf("s|m2"), r.bizumRejected)
    }

    @Test fun norma43FechasYConceptosComunes() {
        assertEquals("2026-11-30", Norma43.date("261130"))
        assertNull(Norma43.date("261332"))
        assertEquals("Recibo domiciliado", Norma43.commonConcept("03"))
        assertEquals("12.50", BankFiles.numberText(12.5))
        assertEquals("-0.05", BankFiles.numberText(-0.05))
        assertEquals("2026-12-01", BankFiles.serialDate(serial(LocalDate(2026, 12, 1)).toDouble()))
    }

    // ───────────── Revisión (11-dic): casos límite ─────────────

    @Test fun elSeguroDelCocheNoSaleDosVecesYLasFichasNoSeConfunden() {
        val coche = Rec("v1", "vehicle", "Coche Ejemplo", endDate = "2027-03-01",
            extra = mapOf("insurer" to "Aseguradora Ejemplo", "policy" to "P-123", "insuranceCents" to "40000"))
        val seguro = Rec("ins1", "insurance", "Seguro coche", status = "Coche", endDate = "2027-03-01",
            extra = mapOf("aseguradora" to "Aseguradora Ejemplo", "poliza" to "P 123"), entries = listOf(RecEntry("2026-03-01", 40_000)))
        val dos = Provisions.detect(AppData(records = listOf(coche, seguro)), dic11)
        assertEquals(listOf("ins:ins1"), dos.map { it.key }, "la misma póliza en Garaje y en Seguros es una sola hucha")
        // Otra póliza (otro coche) sí sale.
        val otro = coche.copy(id = "v2", extra = coche.extra + ("policy" to "Q-999"))
        assertEquals(setOf("ins:ins1", "car:v2"), Provisions.detect(AppData(records = listOf(otro, seguro)), dic11).map { it.key }.toSet())
        // «rec:ins10:…» es de otra ficha, no de «ins1».
        assertFalse(Provisions.fromRec(mv(100, "2026-01-01", source = "rec:ins10:2026-01-01"), "ins1"))
        assertTrue(Provisions.fromRec(mv(100, "2026-01-01", source = "rec:ins1:2026-01-01"), "ins1"))
        assertTrue(Provisions.fromRec(mv(100, "2026-01-01", source = "rec:ins1"), "ins1"))
    }

    @Test fun bizumSinNombreConDosGastosPosiblesNoSePropone() {
        val store = Store()
        // El Bizum llega el día antes del segundo gasto (cabe en su margen) y después del primero: podría ser de cualquiera.
        val e1 = mv(4_000, "2026-11-25", "CINE EJEMPLO", category = "Ocio")
        val e2 = mv(4_000, "2026-11-30", "BOLERA EJEMPLO", category = "Ocio")
        val anon = bizum(2_000, "2026-11-29", "BIZUM RECIBIDO")
        store.update { it.copy(movements = listOf(e1, e2, anon)) }
        store.markShared(e1.id, "Pablo", 2_000)
        store.markShared(e2.id, "Iker", 2_000)
        assertTrue(SharedSpend.proposals(store.data.value).isEmpty())
    }

    @Test fun aMediasNoSePuedeDeberMasQueElGasto() {
        val store = Store()
        val e = cena()
        store.update { it.copy(movements = listOf(e)) }
        assertNotNull(store.markShared(e.id, "Ana", 3_000))
        assertNotNull(store.markShared(e.id, "Luis", 3_000))
        assertNull(store.markShared(e.id, "Iker", 100), "ya está repartido todo el gasto")
        assertEquals(2, store.data.value.sharedExpenses.size)
    }
}
