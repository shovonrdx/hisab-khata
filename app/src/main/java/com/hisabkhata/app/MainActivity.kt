package com.hisabkhata.app

import android.Manifest
import android.app.DatePickerDialog
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.hisabkhata.app.data.TransactionStore
import com.hisabkhata.app.databinding.ActivityMainBinding
import com.hisabkhata.app.model.Account
import com.hisabkhata.app.model.Transaction
import com.hisabkhata.app.ui.TransactionAdapter
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: TransactionStore
    private lateinit var adapter: TransactionAdapter
    private lateinit var driveBackup: DriveBackupManager

    private var accounts: List<Account> = emptyList()
    private var selectedAccountId: Long = 1L
    private var filterDateMillis: Long? = null // start-of-day millis for filter

    // For OCR
    private var pendingScanTargetAmount: TextInputEditText? = null
    private var pendingScanTargetNote: TextInputEditText? = null
    private var tempCameraUri: Uri? = null
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private val signInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            task.getResult(ApiException::class.java)
            Toast.makeText(this, R.string.sign_in_success, Toast.LENGTH_SHORT).show()
            invalidateOptionsMenu()
            // After sign-in, offer to restore if local is empty
            maybePromptRestore()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.sign_in_fail, Toast.LENGTH_SHORT).show()
        }
    }

    private val cameraPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else Toast.makeText(this, R.string.camera_permission_needed, Toast.LENGTH_SHORT).show()
    }

    private val takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = tempCameraUri
        if (success && uri != null) runOcrOnUri(uri)
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runOcrOnUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        store = TransactionStore(this)
        driveBackup = DriveBackupManager(this)

        adapter = TransactionAdapter { tx -> confirmDeleteTransaction(tx) }
        binding.rvTransactions.layoutManager = LinearLayoutManager(this)
        binding.rvTransactions.adapter = adapter

        binding.fabAdd.setOnClickListener { showAddTransactionDialog() }
        binding.btnFilterDate.setOnClickListener { showDateFilterPicker() }
        binding.btnFilterDate.setOnLongClickListener {
            filterDateMillis = null
            binding.tvDateFilter.text = "সব তারিখ"
            refresh()
            true
        }

        setupTabs()
        refresh()
        maybePromptGoogleSignIn()
    }

    private fun setupTabs() {
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                val acc = accounts.getOrNull(tab?.position ?: 0) ?: return
                selectedAccountId = acc.id
                filterDateMillis = null
                binding.tvDateFilter.text = "সব তারিখ"
                refresh()
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })

        // Long press to delete non-default account
        binding.tabLayout.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {}
        })
    }

    private fun loadAccounts() {
        accounts = store.getAccounts()
        if (accounts.none { it.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull()?.id ?: 1L
        }
        val selectedIndex = accounts.indexOfFirst { it.id == selectedAccountId }.coerceAtLeast(0)

        // Rebuild tabs only if changed
        val currentNames = (0 until binding.tabLayout.tabCount).map { binding.tabLayout.getTabAt(it)?.text?.toString() }
        val newNames = accounts.map { it.name }
        if (currentNames != newNames) {
            binding.tabLayout.removeAllTabs()
            accounts.forEach { acc ->
                binding.tabLayout.addTab(binding.tabLayout.newTab().setText(acc.name))
            }
            // Attach long click listeners on tabs
            for (i in 0 until binding.tabLayout.tabCount) {
                val tabView = binding.tabLayout.getTabAt(i)?.view
                tabView?.setOnLongClickListener {
                    val acc = accounts.getOrNull(i) ?: return@setOnLongClickListener false
                    confirmDeleteAccount(acc)
                    true
                }
            }
            binding.tabLayout.getTabAt(selectedIndex)?.select()
        }
    }

    private fun refresh() {
        loadAccounts()
        val all = store.transactionsFor(selectedAccountId)
        val filtered = if (filterDateMillis != null) {
            val start = startOfDay(filterDateMillis!!)
            val end = start + 24L * 60 * 60 * 1000 - 1
            all.filter { it.timestamp in start..end }
        } else all

        val income = filtered.filter { it.type == Transaction.Type.INCOME }.sumOf { it.amount }
        val expense = filtered.filter { it.type == Transaction.Type.EXPENSE }.sumOf { it.amount }
        val balance = income - expense

        binding.tvBalance.text = formatMoney(balance)
        binding.tvIncome.text = formatMoney(income)
        binding.tvExpense.text = formatMoney(expense)

        adapter.submit(filtered)
        binding.tvEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun formatMoney(amount: Double): String {
        val abs = kotlin.math.abs(amount)
        val num = if (abs == abs.toLong().toDouble()) {
            String.format(Locale("bn", "BD"), "%,d", abs.toLong())
        } else {
            String.format(Locale("bn", "BD"), "%,.2f", abs)
        }
        val sign = if (amount < 0) "- " else ""
        return "$sign৳ $num"
    }

    private fun showAddTransactionDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_transaction, null)
        val toggleType = dialogView.findViewById<MaterialButtonToggleGroup>(R.id.toggleType)
        val etAmount = dialogView.findViewById<TextInputEditText>(R.id.etAmount)
        val etNote = dialogView.findViewById<TextInputEditText>(R.id.etNote)
        val etDate = dialogView.findViewById<TextInputEditText>(R.id.etDate)
        val btnScan = dialogView.findViewById<MaterialButton>(R.id.btnScan)
        val btnSave = dialogView.findViewById<MaterialButton>(R.id.btnSave)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancel)

        toggleType.check(R.id.btnTypeExpense)

        val cal = Calendar.getInstance()
        val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale("bn", "BD"))
        etDate.setText(dateFormat.format(cal.time))

        etDate.setOnClickListener {
            DatePickerDialog(this, { _, y, m, d ->
                cal.set(Calendar.YEAR, y)
                cal.set(Calendar.MONTH, m)
                cal.set(Calendar.DAY_OF_MONTH, d)
                etDate.setText(dateFormat.format(cal.time))
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .create()

        btnScan.setOnClickListener {
            pendingScanTargetAmount = etAmount
            pendingScanTargetNote = etNote
            showScanChooser()
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val amountText = etAmount.text?.toString()?.trim().orEmpty()
                .replace(",", "")
                .replace("৳", "")
                .replace(" ", "")
            val amount = amountText.toDoubleOrNull()
            if (amount == null || amount <= 0.0) {
                etAmount.error = getString(R.string.amount_error)
                return@setOnClickListener
            }
            val type = if (toggleType.checkedButtonId == R.id.btnTypeIncome) {
                Transaction.Type.INCOME
            } else {
                Transaction.Type.EXPENSE
            }
            val note = etNote.text?.toString()?.trim().orEmpty()
            // preserve selected date but use current time-of-day for ordering
            val now = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, now.get(Calendar.HOUR_OF_DAY))
            cal.set(Calendar.MINUTE, now.get(Calendar.MINUTE))
            cal.set(Calendar.SECOND, now.get(Calendar.SECOND))

            val tx = Transaction(
                id = System.currentTimeMillis(),
                accountId = selectedAccountId,
                type = type,
                amount = amount,
                note = note,
                timestamp = cal.timeInMillis
            )
            store.addTransaction(tx)
            dialog.dismiss()
            refresh()
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        }

        dialog.show()
    }
    private fun showScanChooser() {
        val options = arrayOf(getString(R.string.scan_camera), getString(R.string.scan_gallery))
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.scan)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            launchCamera()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                    1 -> pickImageLauncher.launch("image/*")
                }
            }
            .show()
    }

    private fun launchCamera() {
        val dir = File(cacheDir, "images").apply { mkdirs() }
        val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        tempCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun runOcrOnUri(uri: Uri) {
        try {
            val image = InputImage.fromFilePath(this, uri)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val text = visionText.text?.trim().orEmpty()
                    if (text.isBlank()) {
                        Toast.makeText(this, R.string.scan_no_text, Toast.LENGTH_SHORT).show()
                        return@addOnSuccessListener
                    }
                    // Extract first number as amount, rest as note
                    val numberRegex = Regex("""([0-9০-৯]+(?:[.,][0-9০-৯]+)?)""")
                    val match = numberRegex.find(text)
                    val amountStr = match?.value?.let { toEnglishDigits(it).replace(",", "") }
                    val noteStr = text.replace("\n", " ").trim()

                    pendingScanTargetAmount?.let { et ->
                        if (!amountStr.isNullOrBlank() && et.text.isNullOrBlank()) {
                            et.setText(amountStr)
                        }
                    }
                    pendingScanTargetNote?.let { et ->
                        val existing = et.text?.toString()?.trim().orEmpty()
                        if (existing.isBlank()) et.setText(noteStr) else et.setText("$existing $noteStr")
                    }
                    Toast.makeText(this, R.string.scan_found, Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener {
                    Toast.makeText(this, R.string.scan_no_text, Toast.LENGTH_SHORT).show()
                }
        } catch (_: Exception) {
            Toast.makeText(this, R.string.scan_no_text, Toast.LENGTH_SHORT).show()
        }
    }

    private fun toEnglishDigits(input: String): String {
        val bnDigits = charArrayOf('০','১','২','৩','৪','৫','৬','৭','৮','৯')
        var out = input
        bnDigits.forEachIndexed { i, c -> out = out.replace(c, ('0' + i)) }
        return out
    }

    private fun confirmDeleteTransaction(tx: Transaction) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete)
            .setMessage(R.string.delete_confirm)
            .setNegativeButton(R.string.no, null)
            .setPositiveButton(R.string.yes) { _, _ ->
                store.deleteTransaction(tx.id)
                refresh()
                Toast.makeText(this, R.string.deleted, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showAddAccountDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_account, null)
        val etName = view.findViewById<TextInputEditText>(R.id.etAccountName)
        val btnSave = view.findViewById<MaterialButton>(R.id.btnSaveAccount)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancelAccount)

        val dialog = MaterialAlertDialogBuilder(this).setView(view).create()
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val name = etName.text?.toString()?.trim().orEmpty()
            if (name.isBlank()) {
                etName.error = getString(R.string.account_name_error)
                return@setOnClickListener
            }
            val exists = store.getAccounts().any { it.name.equals(name, ignoreCase = true) }
            if (exists) {
                etName.error = getString(R.string.account_exists)
                return@setOnClickListener
            }
            val acc = store.addAccount(name)
            selectedAccountId = acc.id
            dialog.dismiss()
            refresh()
            // select the new tab
            val idx = accounts.indexOfFirst { it.id == acc.id }
            if (idx >= 0) binding.tabLayout.getTabAt(idx)?.select()
            Toast.makeText(this, R.string.account_added, Toast.LENGTH_SHORT).show()
        }
        dialog.show()
    }

    private fun confirmDeleteAccount(account: Account) {
        if (account.isDefault) {
            Toast.makeText(this, R.string.cannot_delete_default, Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_account)
            .setMessage(getString(R.string.delete_account_confirm) + "\n\n(${account.name})")
            .setNegativeButton(R.string.no, null)
            .setPositiveButton(R.string.yes) { _, _ ->
                store.deleteAccount(account.id)
                selectedAccountId = store.getAccounts().firstOrNull()?.id ?: 1L
                refresh()
                Toast.makeText(this, R.string.account_deleted, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showDateFilterPicker() {
        val cal = Calendar.getInstance()
        filterDateMillis?.let { cal.timeInMillis = it }
        DatePickerDialog(this, { _, y, m, d ->
            val c = Calendar.getInstance()
            c.set(y, m, d, 0, 0, 0)
            c.set(Calendar.MILLISECOND, 0)
            filterDateMillis = c.timeInMillis
            val fmt = SimpleDateFormat("dd MMM yyyy", Locale("bn", "BD"))
            binding.tvDateFilter.text = "তারিখ: ${fmt.format(Date(filterDateMillis!!))} (সব দেখতে দীর্ঘ চাপুন)"
            refresh()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun startOfDay(millis: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = millis
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun exportCurrentAccount() {
        val account = accounts.find { it.id == selectedAccountId } ?: return
        val txs = store.transactionsFor(account.id)
        val file = ExcelExporter.export(this, account, txs)
        if (file != null) {
            Toast.makeText(this, R.string.export_success, Toast.LENGTH_SHORT).show()
            ExcelExporter.share(this, file)
        } else {
            Toast.makeText(this, R.string.export_fail, Toast.LENGTH_SHORT).show()
        }
    }

    private fun maybePromptGoogleSignIn() {
        val prefs = getSharedPreferences("hisab_prefs", MODE_PRIVATE)
        val prompted = prefs.getBoolean("backup_prompted", false)
        if (prompted || driveBackup.isSignedIn()) return
        prefs.edit().putBoolean("backup_prompted", true).apply()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_prompt_title)
            .setMessage(R.string.backup_prompt_msg)
            .setNegativeButton(R.string.not_now, null)
            .setPositiveButton(R.string.sign_in) { _, _ ->
                signInLauncher.launch(driveBackup.getSignInIntent())
            }
            .show()
    }

    private fun maybePromptRestore() {
        // If local data is basically empty, offer restore
        val data = store.load()
        if (data.transactions.isNotEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.restore_from_drive)
            .setMessage("Google Drive থেকে আগের ব্যাকআপ পাওয়া গেলে রিস্টোর করা যাবে।")
            .setNegativeButton(R.string.not_now, null)
            .setPositiveButton(R.string.restore_from_drive) { _, _ -> restoreFromDrive() }
            .show()
    }

    private fun backupToDrive() {
        if (!driveBackup.isSignedIn()) {
            Toast.makeText(this, R.string.sign_in_first, Toast.LENGTH_SHORT).show()
            signInLauncher.launch(driveBackup.getSignInIntent())
            return
        }
        val json = store.exportJson().ifBlank { "{\"accounts\":[],\"transactions\":[]}" }
        Toast.makeText(this, "ব্যাকআপ হচ্ছে...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val result = driveBackup.backup(json)
            if (result.isSuccess) {
                Toast.makeText(this@MainActivity, R.string.backup_success, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@MainActivity, getString(R.string.backup_fail) + ": " + (result.exceptionOrNull()?.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun restoreFromDrive() {
        if (!driveBackup.isSignedIn()) {
            Toast.makeText(this, R.string.sign_in_first, Toast.LENGTH_SHORT).show()
            signInLauncher.launch(driveBackup.getSignInIntent())
            return
        }
        Toast.makeText(this, "রিস্টোর হচ্ছে...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val result = driveBackup.restore()
            if (result.isSuccess) {
                val ok = store.importJson(result.getOrNull().orEmpty())
                if (ok) {
                    selectedAccountId = store.getAccounts().firstOrNull()?.id ?: 1L
                    refresh()
                    Toast.makeText(this@MainActivity, R.string.restore_success, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this@MainActivity, R.string.restore_fail, Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(this@MainActivity, getString(R.string.restore_fail) + ": " + (result.exceptionOrNull()?.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        val signedIn = driveBackup.isSignedIn()
        menu.findItem(R.id.action_google_sign_in)?.isVisible = !signedIn
        menu.findItem(R.id.action_sign_out)?.isVisible = signedIn
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_add_account -> { showAddAccountDialog(); true }
            R.id.action_export -> { exportCurrentAccount(); true }
            R.id.action_google_sign_in -> { signInLauncher.launch(driveBackup.getSignInIntent()); true }
            R.id.action_backup -> { backupToDrive(); true }
            R.id.action_restore -> { restoreFromDrive(); true }
            R.id.action_sign_out -> {
                driveBackup.signOut {
                    Toast.makeText(this, R.string.sign_out_success, Toast.LENGTH_SHORT).show()
                    invalidateOptionsMenu()
                }
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }
}
