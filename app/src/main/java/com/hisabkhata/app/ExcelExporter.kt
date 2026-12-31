package com.hisabkhata.app

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.hisabkhata.app.model.Account
import com.hisabkhata.app.model.Debt
import com.hisabkhata.app.model.Transaction
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExcelExporter {

    /**
     * Exports transactions to a SpreadsheetML (.xls) file that Excel can open.
     * No external library needed.
     */
    fun export(
        context: Context,
        account: Account,
        transactions: List<Transaction>,
        debts: List<Debt> = emptyList()
    ): File? {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            val fileNameSafe = account.name.replace("[^a-zA-Z0-9_\\-\\u0980-\\u09FF]".toRegex(), "_")
            val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(outDir, "hisab_khata_${fileNameSafe}.xls")

            val sb = StringBuilder()
            sb.append("""<?xml version="1.0" encoding="UTF-8"?>""")
            sb.append("""<?mso-application progid="Excel.Sheet"?>""")
            sb.append(
                """<Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet"
 xmlns:o="urn:schemas-microsoft-com:office:office"
 xmlns:x="urn:schemas-microsoft-com:office:excel"
 xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">"""
            )
            sb.append("<Styles>")
            sb.append("""<Style ss:ID="Header"><Font ss:Bold="1"/><Interior ss:Color="#D9F2E6" ss:Pattern="Solid"/></Style>""")
            sb.append("""<Style ss:ID="Income"><Font ss:Color="#1E9E63"/></Style>""")
            sb.append("""<Style ss:ID="Expense"><Font ss:Color="#E05252"/></Style>""")
            sb.append("</Styles>")
            sb.append("<Worksheet ss:Name=\"${escapeXml(account.name)}\">")
            sb.append("<Table>")

            // Header
            sb.append("<Row ss:StyleID=\"Header\">")
            listOf("তারিখ", "ধরন", "পরিমাণ", "বিবরণ").forEach {
                sb.append("<Cell><Data ss:Type=\"String\">${escapeXml(it)}</Data></Cell>")
            }
            sb.append("</Row>")

            for (t in transactions.sortedBy { it.timestamp }) {
                val typeLabel = if (t.type == Transaction.Type.INCOME) "আয়" else "ব্যয়"
                val style = if (t.type == Transaction.Type.INCOME) "Income" else "Expense"
                sb.append("<Row>")
                sb.append("<Cell><Data ss:Type=\"String\">${escapeXml(sdf.format(Date(t.timestamp)))}</Data></Cell>")
                sb.append("<Cell ss:StyleID=\"$style\"><Data ss:Type=\"String\">${escapeXml(typeLabel)}</Data></Cell>")
                sb.append("<Cell ss:StyleID=\"$style\"><Data ss:Type=\"Number\">${t.amount}</Data></Cell>")
                sb.append("<Cell><Data ss:Type=\"String\">${escapeXml(t.note)}</Data></Cell>")
                sb.append("</Row>")
            }

            // Summary
            val income = transactions.filter { it.type == Transaction.Type.INCOME }.sumOf { it.amount }
            val expense = transactions.filter { it.type == Transaction.Type.EXPENSE }.sumOf { it.amount }
            val balance = income - expense
            sb.append("<Row/>")
            sb.append("<Row><Cell><Data ss:Type=\"String\">মোট আয়</Data></Cell><Cell/><Cell><Data ss:Type=\"Number\">$income</Data></Cell></Row>")
            sb.append("<Row><Cell><Data ss:Type=\"String\">মোট ব্যয়</Data></Cell><Cell/><Cell><Data ss:Type=\"Number\">$expense</Data></Cell></Row>")
            sb.append("<Row><Cell><Data ss:Type=\"String\">ব্যালেন্স</Data></Cell><Cell/><Cell><Data ss:Type=\"Number\">$balance</Data></Cell></Row>")

            sb.append("</Table></Worksheet>")

            // Second worksheet: দেনা-পাওনা
            sb.append("<Worksheet ss:Name=\"দেনা-পাওনা\">")
            sb.append("<Table>")
            sb.append("<Row ss:StyleID=\"Header\">")
            listOf("তারিখ", "ধরন", "নাম", "পরিমাণ", "নোট").forEach {
                sb.append("<Cell><Data ss:Type=\"String\">${escapeXml(it)}</Data></Cell>")
            }
            sb.append("</Row>")
            for (d in debts.sortedBy { it.timestamp }) {
                val typeLabel = if (d.type == Debt.Type.RECEIVABLE) "পাওনা" else "দেনা"
                val style = if (d.type == Debt.Type.RECEIVABLE) "Income" else "Expense"
                sb.append("<Row>")
                sb.append("<Cell><Data ss:Type=\"String\">${escapeXml(sdf.format(Date(d.timestamp)))}</Data></Cell>")
                sb.append("<Cell ss:StyleID=\"$style\"><Data ss:Type=\"String\">${escapeXml(typeLabel)}</Data></Cell>")
                sb.append("<Cell><Data ss:Type=\"String\">${escapeXml(d.person)}</Data></Cell>")
                sb.append("<Cell ss:StyleID=\"$style\"><Data ss:Type=\"Number\">${d.amount}</Data></Cell>")
                sb.append("<Cell><Data ss:Type=\"String\">${escapeXml(d.note)}</Data></Cell>")
                sb.append("</Row>")
            }
            val totalReceivable = debts.filter { it.type == Debt.Type.RECEIVABLE }.sumOf { it.amount }
            val totalPayable = debts.filter { it.type == Debt.Type.PAYABLE }.sumOf { it.amount }
            sb.append("<Row/>")
            sb.append("<Row><Cell><Data ss:Type=\"String\">মোট পাওনা</Data></Cell><Cell/><Cell/><Cell><Data ss:Type=\"Number\">$totalReceivable</Data></Cell></Row>")
            sb.append("<Row><Cell><Data ss:Type=\"String\">মোট দেনা</Data></Cell><Cell/><Cell/><Cell><Data ss:Type=\"Number\">$totalPayable</Data></Cell></Row>")
            sb.append("</Table></Worksheet>")
            sb.append("</Workbook>")
            outFile.writeText(sb.toString())
            outFile
        } catch (_: Exception) {
            null
        }
    }

    fun share(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.ms-excel"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "হিসাব খাতা এক্সপোর্ট")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share)))
    }

    private fun escapeXml(s: String): String {
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
