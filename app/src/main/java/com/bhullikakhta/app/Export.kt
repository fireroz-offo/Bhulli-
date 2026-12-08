package com.bhullikakhta.app

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

fun outDir(ctx: Context): File = (ctx.getExternalFilesDir(null) ?: ctx.filesDir).let { File(it, "BHULLI_KA_KHTA").apply { mkdirs() } }
private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
private fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

fun pdfStatement(ctx: Context, c: Customer, ts: List<Txn>, balance: Long): File {
    val doc = PdfDocument(); val paint = Paint().apply { textSize = 11f }
    var n = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create()); var cv = page.canvas; var y = 40f
    fun line(s: String) {
        if (y > 800) { doc.finishPage(page); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create()); cv = page.canvas; y = 40f }
        cv.drawText(s, 30f, y, paint); y += 18f
    }
    line("BHULLI KA KHTA - Customer Statement"); line("Customer: ${c.name}  Mobile: ${c.mobile}")
    line("Opening balance: ${money(c.openingBalance)}"); line("Generated: ${fmtDate(now())}"); line("")
    ts.filter { it.customerId == c.id }.sortedBy { it.date }.forEach {
        line("${fmtDate(it.date)}  ${it.type.padEnd(12)} ${money(it.amount).padStart(14)}  ${it.method} ${it.note}".take(95))
    }
    line(""); line("CURRENT BALANCE: ${money(balance)}  (positive = customer owes, negative = advance)")
    doc.finishPage(page)
    val f = File(outDir(ctx), "statement_${c.name.replace(" ", "_")}_${stamp()}.pdf")
    f.outputStream().use { doc.writeTo(it) }; doc.close(); return f
}

fun csvAll(ctx: Context, cs: List<Customer>, ts: List<Txn>, sales: List<Sale>, es: List<MoneyEntry>): File {
    val sb = StringBuilder("\uFEFFCUSTOMERS\nName,Mobile,Opening,Balance\n")
    cs.forEach { sb.append("${q(it.name)},${q(it.mobile)},${it.openingBalance / 100.0},${bal(it, ts) / 100.0}\n") }
    sb.append("\nLEDGER\nDate,Customer,Type,Amount,Method,Reference,Note\n")
    val names = cs.associate { it.id to it.name }
    ts.forEach { sb.append("${fmtDate(it.date)},${q(names[it.customerId] ?: "")},${it.type},${it.amount / 100.0},${it.method},${q(it.reference)},${q(it.note)}\n") }
    sb.append("\nSALES\nDate,Item,Qty,UnitPrice,Discount,Total,Type\n")
    sales.forEach { sb.append("${fmtDate(it.date)},${q(it.description)},${it.quantity},${it.unitPrice / 100.0},${it.discount / 100.0},${it.total / 100.0},${it.paymentType}\n") }
    sb.append("\nEXPENSE_INCOME\nDate,Kind,Category,Amount,Method,Description\n")
    es.forEach { sb.append("${fmtDate(it.date)},${it.kind},${q(it.category)},${it.amount / 100.0},${it.method},${q(it.description)}\n") }
    return File(outDir(ctx), "export_${stamp()}.csv").apply { writeText(sb.toString()) }
}

fun backupDb(ctx: Context, db: Db): File {
    db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").close()
    return File(outDir(ctx), "backup_${stamp()}.db").also { ctx.getDatabasePath("bhulli.db").copyTo(it, overwrite = true) }
}
