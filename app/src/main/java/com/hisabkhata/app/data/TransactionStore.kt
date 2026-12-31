package com.hisabkhata.app.data

import android.content.Context
import com.hisabkhata.app.model.Account
import com.hisabkhata.app.model.Transaction
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local JSON storage for accounts and transactions.
 * Stored in app-private storage so it works fully offline.
 */
class TransactionStore(private val context: Context) {

    private val file: File get() = File(context.filesDir, "hisab_data.json")

    data class StoreData(
        val accounts: MutableList<Account>,
        val transactions: MutableList<Transaction>
    )

    fun load(): StoreData {
        if (!file.exists()) return defaultData()
        return try {
            val text = file.readText()
            if (text.isBlank()) return defaultData()
            val root = JSONObject(text)
            val accounts = mutableListOf<Account>()
            val accArr = root.optJSONArray("accounts") ?: JSONArray()
            for (i in 0 until accArr.length()) {
                val o = accArr.getJSONObject(i)
                accounts.add(
                    Account(
                        id = o.getLong("id"),
                        name = o.getString("name"),
                        isDefault = o.optBoolean("isDefault", false)
                    )
                )
            }
            val txs = mutableListOf<Transaction>()
            val txArr = root.optJSONArray("transactions") ?: JSONArray()
            for (i in 0 until txArr.length()) {
                val o = txArr.getJSONObject(i)
                txs.add(
                    Transaction(
                        id = o.getLong("id"),
                        accountId = o.getLong("accountId"),
                        type = Transaction.Type.valueOf(o.getString("type")),
                        amount = o.getDouble("amount"),
                        note = o.optString("note", ""),
                        timestamp = o.getLong("timestamp")
                    )
                )
            }
            val data = StoreData(if (accounts.isEmpty()) mutableListOf(defaultAccount()) else accounts, txs)
            ensureDefault(data)
            data
        } catch (_: Exception) {
            defaultData()
        }
    }

    fun save(data: StoreData) {
        ensureDefault(data)
        val root = JSONObject()
        val accArr = JSONArray()
        for (a in data.accounts) {
            val o = JSONObject()
            o.put("id", a.id)
            o.put("name", a.name)
            o.put("isDefault", a.isDefault)
            accArr.put(o)
        }
        val txArr = JSONArray()
        for (t in data.transactions) {
            val o = JSONObject()
            o.put("id", t.id)
            o.put("accountId", t.accountId)
            o.put("type", t.type.name)
            o.put("amount", t.amount)
            o.put("note", t.note)
            o.put("timestamp", t.timestamp)
            txArr.put(o)
        }
        root.put("accounts", accArr)
        root.put("transactions", txArr)
        file.writeText(root.toString())
    }

    fun addAccount(name: String): Account {
        val data = load()
        val account = Account(id = System.currentTimeMillis(), name = name.trim(), isDefault = false)
        data.accounts.add(account)
        save(data)
        return account
    }

    fun renameAccount(id: Long, newName: String) {
        val data = load()
        val idx = data.accounts.indexOfFirst { it.id == id }
        if (idx >= 0) {
            data.accounts[idx] = data.accounts[idx].copy(name = newName.trim())
            save(data)
        }
    }

    fun deleteAccount(id: Long): Boolean {
        val data = load()
        val target = data.accounts.find { it.id == id } ?: return false
        if (target.isDefault) return false
        data.accounts.removeAll { it.id == id }
        data.transactions.removeAll { it.accountId == id }
        save(data)
        return true
    }

    fun addTransaction(tx: Transaction) {
        val data = load()
        data.transactions.add(0, tx)
        save(data)
    }

    fun deleteTransaction(id: Long) {
        val data = load()
        data.transactions.removeAll { it.id == id }
        save(data)
    }

    fun transactionsFor(accountId: Long): List<Transaction> {
        return load().transactions.filter { it.accountId == accountId }
    }

    fun getAccounts(): List<Account> = load().accounts

    fun exportJson(): String = if (file.exists()) file.readText() else ""

    fun importJson(json: String): Boolean {
        return try {
            val root = JSONObject(json)
            // basic validation
            root.optJSONArray("accounts") ?: return false
            root.optJSONArray("transactions") ?: return false
            file.writeText(root.toString())
            // normalize through load/save
            val data = load()
            save(data)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getFile(): File = file

    private fun defaultAccount() = Account(id = 1L, name = "ব্যক্তিগত", isDefault = true)

    private fun defaultData(): StoreData = StoreData(mutableListOf(defaultAccount()), mutableListOf())

    private fun ensureDefault(data: StoreData) {
        if (data.accounts.none { it.isDefault }) {
            data.accounts.add(0, defaultAccount())
        }
        // make sure there is exactly one default flag true for the personal account name/id fallback
        var seenDefault = false
        data.accounts.replaceAll { a ->
            if (a.isDefault) {
                if (seenDefault) a.copy(isDefault = false) else {
                    seenDefault = true
                    a
                }
            } else a
        }
        if (!seenDefault && data.accounts.isNotEmpty()) {
            data.accounts[0] = data.accounts[0].copy(isDefault = true)
        }
    }
}
