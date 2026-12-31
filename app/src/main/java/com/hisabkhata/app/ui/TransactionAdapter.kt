package com.hisabkhata.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.hisabkhata.app.R
import com.hisabkhata.app.model.Transaction
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TransactionAdapter(
    private val onLongClick: (Transaction) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed class Row {
        data class Header(val label: String) : Row()
        data class Item(val tx: Transaction) : Row()
    }

    private val rows = mutableListOf<Row>()
    private val dateKeyFormat = SimpleDateFormat("yyyyMMdd", Locale.US)
    private val dateLabelFormat = SimpleDateFormat("d MMMM yyyy", Locale("bn", "BD"))
    private val timeFormat = SimpleDateFormat("hh:mm a", Locale("bn", "BD"))

    fun submit(list: List<Transaction>) {
        rows.clear()
        // group by day, newest day first; within the day newest first
        val grouped = list.sortedByDescending { it.timestamp }
            .groupBy { dateKeyFormat.format(Date(it.timestamp)) }
        for ((dayKey, txs) in grouped) {
            val day = txs.first().timestamp
            rows.add(Row.Header(dayLabel(day, dayKey)))
            txs.forEach { rows.add(Row.Item(it)) }
        }
        notifyDataSetChanged()
    }

    private fun dayLabel(millis: Long, dayKey: String): String {
        val cal = Calendar.getInstance()
        val todayKey = dateKeyFormat.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val yesterdayKey = dateKeyFormat.format(cal.time)
        val prefix = when (dayKey) {
            todayKey -> "আজ"
            yesterdayKey -> "গতকাল"
            else -> null
        }
        val date = dateLabelFormat.format(Date(millis))
        return if (prefix != null) "$prefix, $date" else date
    }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Header -> 0
        is Row.Item -> 1
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) {
            HeaderVH(inflater.inflate(R.layout.item_date_header, parent, false))
        } else {
            VH(inflater.inflate(R.layout.item_transaction, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> (holder as HeaderVH).bind(row.label)
            is Row.Item -> (holder as VH).bind(row.tx)
        }
    }

    override fun getItemCount(): Int = rows.size

    class HeaderVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvDateHeader: TextView = itemView.findViewById(R.id.tvDateHeader)
        fun bind(label: String) {
            tvDateHeader.text = label
        }
    }

    inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvIcon: TextView = itemView.findViewById(R.id.tvIcon)
        private val tvNote: TextView = itemView.findViewById(R.id.tvNote)
        private val tvDate: TextView = itemView.findViewById(R.id.tvDate)
        private val tvAmount: TextView = itemView.findViewById(R.id.tvAmount)

        fun bind(item: Transaction) {
            val ctx = itemView.context
            val isIncome = item.type == Transaction.Type.INCOME
            tvIcon.text = if (isIncome) "↓" else "↑"
            tvIcon.setBackgroundResource(if (isIncome) R.drawable.bg_circle_green else R.drawable.bg_circle_red)
            tvIcon.setTextColor(
                ContextCompat.getColor(ctx, if (isIncome) R.color.income_green else R.color.expense_red)
            )
            tvNote.text = item.note.ifBlank { if (isIncome) "আয়" else "ব্যয়" }
            tvDate.text = timeFormat.format(Date(item.timestamp))
            val sign = if (isIncome) "+" else "-"
            tvAmount.text = "$sign৳ ${formatAmount(item.amount)}"
            tvAmount.setTextColor(
                ContextCompat.getColor(ctx, if (isIncome) R.color.income_green else R.color.expense_red)
            )

            itemView.setOnLongClickListener {
                onLongClick(item)
                true
            }
        }

        private fun formatAmount(amount: Double): String {
            return if (amount == amount.toLong().toDouble()) {
                String.format(Locale("bn", "BD"), "%,d", amount.toLong())
            } else {
                String.format(Locale("bn", "BD"), "%,.2f", amount)
            }
        }
    }
}
