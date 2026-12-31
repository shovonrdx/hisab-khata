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
import java.util.Date
import java.util.Locale

class TransactionAdapter(
    private val onLongClick: (Transaction) -> Unit
) : RecyclerView.Adapter<TransactionAdapter.VH>() {

    private val items = mutableListOf<Transaction>()
    private val dateFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("bn", "BD"))

    fun submit(list: List<Transaction>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_transaction, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvIcon: TextView = itemView.findViewById(R.id.tvIcon)
        private val tvNote: TextView = itemView.findViewById(R.id.tvNote)
        private val tvDate: TextView = itemView.findViewById(R.id.tvDate)
        private val tvAmount: TextView = itemView.findViewById(R.id.tvAmount)

        fun bind(item: Transaction) {
            val ctx = itemView.context
            val isIncome = item.type == Transaction.Type.INCOME
            tvIcon.text = if (isIncome) "↓" else "↑"
            tvIcon.setTextColor(
                ContextCompat.getColor(ctx, if (isIncome) R.color.income_green else R.color.expense_red)
            )
            tvNote.text = item.note.ifBlank { if (isIncome) "আয়" else "ব্যয়" }
            tvDate.text = dateFormat.format(Date(item.timestamp))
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
