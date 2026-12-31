package com.hisabkhata.app

import android.Manifest
import android.app.DatePickerDialog
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.hisabkhata.app.data.TransactionStore
import com.hisabkhata.app.bangla.AvroPhoneticEngine
import com.hisabkhata.app.bangla.BanglishTextWatcher
import com.hisabkhata.app.databinding.ActivityMainBinding
import com.hisabkhata.app.model.Account
import com.hisabkhata.app.model.Debt
import com.hisabkhata.app.model.Transaction
import com.hisabkhata.app.ui.TransactionAdapter
import kotlinx.coroutines.Dispatchers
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
    private var driveBackup: DriveBackupManager? = null

    private var accounts: List<Account> = emptyList()
    private var selectedAccountId: Long = 1L
    private var filterDateMillis: Long? = null // start-of-day millis for filter
    private var suppressTabCallback = false

    // For OCR
    private var pendingScanTargetAmount: TextInputEditText? = null
    private var pendingScanTargetNote: TextInputEditText? = null
    private var scanFromAddDialog = false
    private var activeAddDialog: androidx.appcompat.app.AlertDialog? = null
    private var tempCameraUri: Uri? = null
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private val signInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        try {
            val task = com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(result.data)
            task.getResult(com.google.android.gms.common.api.ApiException::class.java)
            Toast.makeText(this, R.string.sign_in_success, Toast.LENGTH_SHORT).show()
            invalidateOptionsMenu()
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
        try {
            binding = ActivityMainBinding.inflate(layoutInflater)
            setContentView(binding.root)
            setSupportActionBar(binding.toolbar)

            store = TransactionStore(this)
            driveBackup = runCatching { DriveBackupManager(this) }.getOrNull()

            adapter = TransactionAdapter { tx -> confirmDeleteTransaction(tx) }
            binding.rvTransactions.layoutManager = LinearLayoutManager(this)
            binding.rvTransactions.adapter = adapter

            binding.fabAdd.setOnClickListener { showAddTransactionDialog() }
            binding.quickIncome.setOnClickListener { showAddTransactionDialog(presetIncome = true) }
            binding.quickExpense.setOnClickListener { showAddTransactionDialog(presetIncome = false) }
            binding.quickScan.setOnClickListener {
                scanFromAddDialog = false
                pendingScanTargetAmount = null
                pendingScanTargetNote = null
                showScanChooser()
            }
            binding.quickExport.setOnClickListener { exportCurrentAccount() }
            binding.cardDebts.setOnClickListener { showDebtsDialog() }
            binding.btnFilterDate.setOnClickListener { showDateFilterPicker() }
            binding.btnFilterDate.setOnLongClickListener {
                filterDateMillis = null
                binding.tvDateFilter.text = "সব তারিখ"
                refresh()
                true
            }

            binding.tvMonthLabel.text = SimpleDateFormat("MMMM yyyy", Locale("bn", "BD")).format(Date())

            // Load Avro phonetic rules (Banglish -> Bangla) in the background.
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching {
                    assets.open("phonetic.xml").use { AvroPhoneticEngine.init(it) }
                }
            }

            setupTabs()
            refresh()
            maybePromptGoogleSignIn()
            checkForUpdatesSilently()
        } catch (e: Exception) {
            // Prevent white screen crash; show a minimal error message
            Toast.makeText(this, "অ্যাপ চালু করতে সমস্যা: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun setupTabs() {
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                if (suppressTabCallback) return
                val acc = accounts.getOrNull(tab?.position ?: -1) ?: return
                if (selectedAccountId == acc.id) return
                selectedAccountId = acc.id
                filterDateMillis = null
                binding.tvDateFilter.text = "সব তারিখ"
                refreshTransactionsOnly()
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun loadAccounts() {
        accounts = store.getAccounts()
        if (accounts.none { it.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull()?.id ?: 1L
        }
        val selectedIndex = accounts.indexOfFirst { it.id == selectedAccountId }.coerceAtLeast(0)

        val currentNames = (0 until binding.tabLayout.tabCount).map { binding.tabLayout.getTabAt(it)?.text?.toString() }
        val newNames = accounts.map { it.name }
        if (currentNames != newNames) {
            suppressTabCallback = true
            binding.tabLayout.removeAllTabs()
            accounts.forEach { acc ->
                binding.tabLayout.addTab(binding.tabLayout.newTab().setText(acc.name))
            }
            // Attach long click listeners on tabs
            for (i in 0 until binding.tabLayout.tabCount) {
                val tabView = binding.tabLayout.getTabAt(i)?.view
                val index = i
                tabView?.setOnLongClickListener {
                    val acc = accounts.getOrNull(index) ?: return@setOnLongClickListener false
                    confirmDeleteAccount(acc)
                    true
                }
            }
            binding.tabLayout.getTabAt(selectedIndex)?.select()
            suppressTabCallback = false
        } else {
            // Ensure correct selection without triggering callback loop
            val currentSelected = binding.tabLayout.selectedTabPosition
            if (currentSelected != selectedIndex) {
                suppressTabCallback = true
                binding.tabLayout.getTabAt(selectedIndex)?.select()
                suppressTabCallback = false
            }
        }
    }

    private fun refresh() {
        loadAccounts()
        refreshTransactionsOnly()
    }

    private fun refreshTransactionsOnly() {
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
        binding.pbExpenseRatio.progress = if (income > 0.0) {
            ((expense / income) * 100).toInt().coerceIn(0, 100)
        } else if (expense > 0.0) 100 else 0

        adapter.submit(filtered)
        binding.tvEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE

        val debts = store.debtsFor(selectedAccountId)
        val receivable = debts.filter { it.type == Debt.Type.RECEIVABLE }.sumOf { it.amount }
        val payable = debts.filter { it.type == Debt.Type.PAYABLE }.sumOf { it.amount }
        binding.tvReceivable.text = formatMoney(receivable)
        binding.tvPayable.text = formatMoney(payable)
    }

    // ---------------- দেনা-পাওনা (Debts) ----------------

    private fun showDebtsDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_debts, null)
        val container = view.findViewById<android.widget.LinearLayout>(R.id.debtListContainer)
        val tvTotalReceivable = view.findViewById<android.widget.TextView>(R.id.tvTotalReceivable)
        val tvTotalPayable = view.findViewById<android.widget.TextView>(R.id.tvTotalPayable)
        val tvEmpty = view.findViewById<android.widget.TextView>(R.id.tvDebtEmpty)
        val btnAdd = view.findViewById<MaterialButton>(R.id.btnAddDebt)
        val btnClose = view.findViewById<MaterialButton>(R.id.btnCloseDebts)

        val dialog = MaterialAlertDialogBuilder(this).setView(view).create()

        fun render() {
            val debts = store.debtsFor(selectedAccountId).sortedByDescending { it.timestamp }
            val receivable = debts.filter { it.type == Debt.Type.RECEIVABLE }.sumOf { it.amount }
            val payable = debts.filter { it.type == Debt.Type.PAYABLE }.sumOf { it.amount }
            tvTotalReceivable.text = formatMoney(receivable)
            tvTotalPayable.text = formatMoney(payable)
            tvEmpty.visibility = if (debts.isEmpty()) View.VISIBLE else View.GONE
            container.removeAllViews()

            val dateFmt = SimpleDateFormat("d MMM yyyy", Locale("bn", "BD"))
            val itemView = LayoutInflater.from(this)
            for (d in debts) {
                val row = itemView.inflate(R.layout.item_debt, container, false)
                val icon = row.findViewById<android.widget.TextView>(R.id.tvDebtIcon)
                val person = row.findViewById<android.widget.TextView>(R.id.tvDebtPerson)
                val meta = row.findViewById<android.widget.TextView>(R.id.tvDebtMeta)
                val amount = row.findViewById<android.widget.TextView>(R.id.tvDebtAmount)
                val settle = row.findViewById<android.widget.TextView>(R.id.btnSettleDebt)

                val isReceivable = d.type == Debt.Type.RECEIVABLE
                icon.text = if (isReceivable) "↓" else "↑"
                icon.setBackgroundResource(if (isReceivable) R.drawable.bg_circle_green else R.drawable.bg_circle_red)
                icon.setTextColor(ContextCompat.getColor(this, if (isReceivable) R.color.income_green else R.color.expense_red))
                person.text = d.person.ifBlank { if (isReceivable) "পাওনা" else "দেনা" }
                val metaText = buildString {
                    append(if (isReceivable) "পাওনা" else "দেনা")
                    append(" · ")
                    append(dateFmt.format(Date(d.timestamp)))
                    if (d.note.isNotBlank()) {
                        append(" · ")
                        append(d.note)
                    }
                }
                meta.text = metaText
                amount.text = formatMoney(d.amount)
                amount.setTextColor(ContextCompat.getColor(this, if (isReceivable) R.color.income_green else R.color.expense_red))

                settle.setOnClickListener {
                    MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.debt_settled)
                        .setMessage(getString(R.string.debt_settle_confirm) + "\n\n${d.person}")
                        .setNegativeButton(R.string.no, null)
                        .setPositiveButton(R.string.yes) { _, _ ->
                            store.deleteDebt(d.id)
                            render()
                            refreshTransactionsOnly()
                            Toast.makeText(this, R.string.debt_deleted, Toast.LENGTH_SHORT).show()
                        }
                        .show()
                }
                row.setOnLongClickListener {
                    MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.delete)
                        .setMessage(getString(R.string.delete_confirm) + "\n\n${d.person}")
                        .setNegativeButton(R.string.no, null)
                        .setPositiveButton(R.string.yes) { _, _ ->
                            store.deleteDebt(d.id)
                            render()
                            refreshTransactionsOnly()
                            Toast.makeText(this, R.string.debt_deleted, Toast.LENGTH_SHORT).show()
                        }
                        .show()
                    true
                }
                container.addView(row)
            }
        }

        btnAdd.setOnClickListener {
            showAddDebtDialog {
                render()
                refreshTransactionsOnly()
            }
        }
        btnClose.setOnClickListener {
            dialog.dismiss()
            refreshTransactionsOnly()
        }
        render()
        dialog.show()
    }

    private fun showAddDebtDialog(onSaved: () -> Unit) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_debt, null)
        val toggle = view.findViewById<MaterialButtonToggleGroup>(R.id.toggleDebtType)
        val etPerson = view.findViewById<TextInputEditText>(R.id.etPerson)
        val etAmount = view.findViewById<TextInputEditText>(R.id.etDebtAmount)
        val etNote = view.findViewById<TextInputEditText>(R.id.etDebtNote)
        val etDate = view.findViewById<TextInputEditText>(R.id.etDebtDate)
        val btnSave = view.findViewById<MaterialButton>(R.id.btnSaveDebt)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancelDebt)
        val btnBanglish = view.findViewById<MaterialButton>(R.id.btnBanglishDebt)

        attachBanglish(etPerson)
        attachBanglish(etNote)
        bindBanglishToggle(btnBanglish)

        toggle.check(R.id.btnTypeReceivable)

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

        val dialog = MaterialAlertDialogBuilder(this).setView(view).create()
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val person = etPerson.text?.toString()?.trim().orEmpty()
            if (person.isBlank()) {
                etPerson.error = getString(R.string.person_error)
                return@setOnClickListener
            }
            val amountText = etAmount.text?.toString()?.trim().orEmpty()
                .replace(",", "").replace("৳", "").replace(" ", "")
            val amount = amountText.toDoubleOrNull()
            if (amount == null || amount <= 0.0) {
                etAmount.error = getString(R.string.amount_error)
                return@setOnClickListener
            }
            val type = if (toggle.checkedButtonId == R.id.btnTypePayable) Debt.Type.PAYABLE else Debt.Type.RECEIVABLE
            val now = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, now.get(Calendar.HOUR_OF_DAY))
            cal.set(Calendar.MINUTE, now.get(Calendar.MINUTE))
            cal.set(Calendar.SECOND, now.get(Calendar.SECOND))
            store.addDebt(
                Debt(
                    id = System.currentTimeMillis(),
                    accountId = selectedAccountId,
                    type = type,
                    person = person,
                    amount = amount,
                    note = etNote.text?.toString()?.trim().orEmpty(),
                    timestamp = cal.timeInMillis
                )
            )
            dialog.dismiss()
            Toast.makeText(this, R.string.debt_saved, Toast.LENGTH_SHORT).show()
            onSaved()
        }
        dialog.show()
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
    private fun showAddTransactionDialog(presetIncome: Boolean? = null, startScan: Boolean = false) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_transaction, null)
        val toggleType = dialogView.findViewById<MaterialButtonToggleGroup>(R.id.toggleType)
        val etAmount = dialogView.findViewById<TextInputEditText>(R.id.etAmount)
        val etNote = dialogView.findViewById<TextInputEditText>(R.id.etNote)
        val etDate = dialogView.findViewById<TextInputEditText>(R.id.etDate)
        val btnScan = dialogView.findViewById<MaterialButton>(R.id.btnScan)
        val btnBanglish = dialogView.findViewById<MaterialButton>(R.id.btnBanglish)
        val btnSave = dialogView.findViewById<MaterialButton>(R.id.btnSave)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancel)

        attachBanglish(etNote)
        bindBanglishToggle(btnBanglish)

        toggleType.check(if (presetIncome == true) R.id.btnTypeIncome else R.id.btnTypeExpense)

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
            scanFromAddDialog = true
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

        dialog.setOnDismissListener {
            if (activeAddDialog === dialog) activeAddDialog = null
        }
        activeAddDialog = dialog
        dialog.show()
        if (startScan) {
            scanFromAddDialog = true
            pendingScanTargetAmount = etAmount
            pendingScanTargetNote = etNote
            showScanChooser()
        }
    }

    private fun geminiApiKey(): String =
        getSharedPreferences("hisab_prefs", MODE_PRIVATE)
            .getString("gemini_api_key", "").orEmpty().trim()

    private fun geminiModel(): String =
        getSharedPreferences("hisab_prefs", MODE_PRIVATE)
            .getString("gemini_model", GeminiOcr.DEFAULT_MODEL).orEmpty().ifBlank { GeminiOcr.DEFAULT_MODEL }

    private fun showScanChooser() {
        val options = arrayOf(
            getString(R.string.scan_camera),
            getString(R.string.scan_gallery),
            getString(R.string.scan_key_item)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(if (geminiApiKey().isNotBlank()) R.string.scan_chooser_title_ai else R.string.scan_chooser_title_plain)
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
                    2 -> showGeminiKeyDialog()
                }
            }
            .show()
    }

    private fun launchCamera() {
        try {
            val dir = File(cacheDir, "images").apply { mkdirs() }
            val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            tempCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(this, "ক্যামেরা চালু করা যায়নি: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    /** Use Gemini Vision when an API key is set; otherwise fall back to on-device ML Kit OCR. */
    private fun runOcrOnUri(uri: Uri) {
        val key = geminiApiKey()
        if (key.isBlank()) {
            runMlkitOcr(uri)
            return
        }
        Toast.makeText(this, R.string.scan_ai_running, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val result = runCatching {
                val image = GeminiOcr.prepareImage(this@MainActivity, uri)
                    ?: error(getString(R.string.scan_ai_image_error))
                GeminiOcr.scan(key, geminiModel(), image).getOrThrow()
            }
            result.onSuccess { entries ->
                if (entries.isNotEmpty()) {
                    handleScanEntries(entries, null)
                } else {
                    Toast.makeText(this@MainActivity, R.string.scan_ai_empty, Toast.LENGTH_SHORT).show()
                    runMlkitOcr(uri)
                }
            }.onFailure { e ->
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.scan_ai_failed, e.message ?: "Error"),
                    Toast.LENGTH_LONG
                ).show()
                runMlkitOcr(uri)
            }
        }
    }

    /** On-device OCR (ML Kit, Latin script). Used when no Gemini key is set or AI fails. */
    private fun runMlkitOcr(uri: Uri) {
        try {
            val image = InputImage.fromFilePath(this, uri)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val text = visionText.text?.trim().orEmpty()
                    if (text.isBlank()) {
                        Toast.makeText(this, R.string.scan_no_text, Toast.LENGTH_SHORT).show()
                        return@addOnSuccessListener
                    }
                    handleScanEntries(ScanParser.parse(text), text)
                }
                .addOnFailureListener {
                    Toast.makeText(this, R.string.scan_no_text, Toast.LENGTH_SHORT).show()
                }
        } catch (_: Exception) {
            Toast.makeText(this, R.string.scan_no_text, Toast.LENGTH_SHORT).show()
        }
    }

    /** Fill the single add dialog (one entry) or open the editable multi-entry review list. */
    private fun handleScanEntries(entries: List<ScanEntry>, rawText: String?) {
        // If coming from the add dialog and we have 1 or fewer entries, fill the form directly
        if (scanFromAddDialog && entries.size <= 1) {
            val first = entries.firstOrNull()
            val amountStr = first?.amountText
            val noteStr = first?.note?.ifBlank { null }
                ?: rawText?.lines()?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            pendingScanTargetAmount?.let { et ->
                if (!amountStr.isNullOrBlank() && et.text.isNullOrBlank()) et.setText(amountStr)
            }
            pendingScanTargetNote?.let { et ->
                val existing = et.text?.toString()?.trim().orEmpty()
                if (noteStr.isNotBlank() && (existing.isBlank() || existing == noteStr)) {
                    et.setText(noteStr)
                }
            }
            Toast.makeText(this, R.string.scan_found, Toast.LENGTH_SHORT).show()
            return
        }

        // Otherwise, open the multi-entry review dialog
        if (scanFromAddDialog) {
            activeAddDialog?.dismiss()
        }
        val rows = if (entries.isEmpty()) {
            // Fallback: show first few raw OCR lines as a single note entry
            val fallbackNote = rawText.orEmpty().lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(3)
                .joinToString(" ")
                .take(120)
            mutableListOf(ScanEntry(note = fallbackNote))
        } else {
            entries.toMutableList()
        }
        showScanEntriesDialog(rows)
    }

    // ---------------- Settings ----------------

    private fun showSettingsDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)
        val dialog = MaterialAlertDialogBuilder(this).setView(view).create()
        val tvGeminiStatus = view.findViewById<TextView>(R.id.tvGeminiStatus)
        val switchBanglish = view.findViewById<SwitchCompat>(R.id.switchBanglish)

        fun render() {
            val hasKey = geminiApiKey().isNotBlank()
            tvGeminiStatus.text = getString(if (hasKey) R.string.settings_gemini_set else R.string.settings_gemini_not_set)
            switchBanglish.isChecked = isBanglishEnabled()
            val signedIn = driveBackup?.isSignedIn() == true
            view.findViewById<View>(R.id.btnSettingsSignIn).visibility = if (signedIn) View.GONE else View.VISIBLE
            view.findViewById<View>(R.id.btnSettingsSignOut).visibility = if (signedIn) View.VISIBLE else View.GONE
        }

        view.findViewById<View>(R.id.btnSettingsGemini).setOnClickListener {
            dialog.dismiss()
            showGeminiKeyDialog()
        }
        switchBanglish.setOnCheckedChangeListener { _, checked -> setBanglishEnabled(checked) }
        view.findViewById<View>(R.id.btnSettingsAddAccount).setOnClickListener {
            dialog.dismiss()
            showAddAccountDialog()
        }
        view.findViewById<View>(R.id.btnSettingsExport).setOnClickListener {
            dialog.dismiss()
            exportCurrentAccount()
        }
        view.findViewById<View>(R.id.btnSettingsSignIn).setOnClickListener {
            dialog.dismiss()
            driveBackup?.let { signInLauncher.launch(it.getSignInIntent()) }
        }
        view.findViewById<View>(R.id.btnSettingsBackup).setOnClickListener {
            dialog.dismiss()
            backupToDrive()
        }
        view.findViewById<View>(R.id.btnSettingsRestore).setOnClickListener {
            dialog.dismiss()
            restoreFromDrive()
        }
        view.findViewById<View>(R.id.btnSettingsSignOut).setOnClickListener {
            dialog.dismiss()
            driveBackup?.signOut {
                Toast.makeText(this, R.string.sign_out_success, Toast.LENGTH_SHORT).show()
                invalidateOptionsMenu()
            }
        }
        view.findViewById<View>(R.id.btnSettingsUpdate).setOnClickListener {
            dialog.dismiss()
            checkForUpdatesManually()
        }
        view.findViewById<View>(R.id.btnSettingsAbout).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.about_title)
                .setMessage(getString(R.string.about_message, BuildConfig.VERSION_NAME))
                .setPositiveButton(R.string.close, null)
                .show()
        }
        view.findViewById<MaterialButton>(R.id.btnCloseSettings).setOnClickListener { dialog.dismiss() }

        render()
        dialog.show()
    }

    private fun showGeminiKeyDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_gemini_key, null)
        val etKey = view.findViewById<TextInputEditText>(R.id.etGeminiKey)
        etKey.setText(geminiApiKey())
        val builder = MaterialAlertDialogBuilder(this)
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val key = etKey.text?.toString()?.trim().orEmpty()
                getSharedPreferences("hisab_prefs", MODE_PRIVATE).edit()
                    .putString("gemini_api_key", key).apply()
                Toast.makeText(
                    this,
                    if (key.isBlank()) R.string.gemini_key_removed else R.string.gemini_key_saved,
                    Toast.LENGTH_SHORT
                ).show()
            }
        if (geminiApiKey().isNotBlank()) {
            builder.setNeutralButton(R.string.gemini_key_remove) { _, _ ->
                getSharedPreferences("hisab_prefs", MODE_PRIVATE).edit()
                    .remove("gemini_api_key").apply()
                Toast.makeText(this, R.string.gemini_key_removed, Toast.LENGTH_SHORT).show()
            }
        }
        builder.show()
    }

    // ---------------- Multi-entry scan review (স্ক্যান ফলাফল) ----------------

    private inner class ScanRowHolder(
        val root: View,
        val etNote: EditText,
        val etAmount: EditText,
        val btnType: TextView
    ) {
        var type: Transaction.Type = Transaction.Type.EXPENSE
    }

    private fun showScanEntriesDialog(entries: MutableList<ScanEntry>) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_scan_entries, null)
        val container = view.findViewById<LinearLayout>(R.id.scanListContainer)
        val scroll = view.findViewById<ScrollView>(R.id.scanScroll)
        val btnAddRow = view.findViewById<TextView>(R.id.btnAddScanRow)
        val tvTotal = view.findViewById<TextView>(R.id.tvScanTotal)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancelScan)
        val btnSave = view.findViewById<MaterialButton>(R.id.btnSaveScan)

        val holders = mutableListOf<ScanRowHolder>()
        val dialog = MaterialAlertDialogBuilder(this).setView(view).create()

        fun updateTotal() {
            val total = holders.sumOf { h ->
                ScanParser.toEnglishDigits(h.etAmount.text?.toString().orEmpty())
                    .replace(",", "").trim().toDoubleOrNull() ?: 0.0
            }
            tvTotal.text = ScanParser.formatTotal(total)
        }

        fun applyTypeStyle(h: ScanRowHolder) {
            val income = h.type == Transaction.Type.INCOME
            h.btnType.text = getString(if (income) R.string.income else R.string.expense)
            h.btnType.setBackgroundResource(if (income) R.drawable.bg_pill_income else R.drawable.bg_pill_expense)
            h.btnType.setTextColor(
                ContextCompat.getColor(this, if (income) R.color.income_green else R.color.expense_red)
            )
        }

        fun updateScrollHeight() {
            if (holders.size > 3) {
                val rowHeight = (56 * resources.displayMetrics.density).toInt()  // approximate row height
                val totalHeight = holders.size * rowHeight + (holders.size - 1) * 8
                scroll.layoutParams = scroll.layoutParams.apply {
                    height = totalHeight.coerceAtLeast(0)
                }
            } else {
                scroll.layoutParams = scroll.layoutParams.apply {
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                }
            }
        }

        fun addRow(entry: ScanEntry) {
            val row = LayoutInflater.from(this).inflate(R.layout.item_scan_entry, container, false)
            val etNote = row.findViewById<EditText>(R.id.etScanNote)
            val etAmount = row.findViewById<EditText>(R.id.etScanAmount)
            val btnType = row.findViewById<TextView>(R.id.btnScanType)
            val btnRemove = row.findViewById<TextView>(R.id.btnRemoveScanRow)
            val holder = ScanRowHolder(row, etNote, etAmount, btnType)
            holder.type = entry.type
            attachBanglish(etNote)
            etNote.setText(entry.note)
            etAmount.setText(entry.amountText)
            applyTypeStyle(holder)

            val amountWatcher = object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) { updateTotal() }
            }
            etAmount.addTextChangedListener(amountWatcher)

            btnType.setOnClickListener {
                holder.type = if (holder.type == Transaction.Type.INCOME) {
                    Transaction.Type.EXPENSE
                } else {
                    Transaction.Type.INCOME
                }
                applyTypeStyle(holder)
            }
            btnRemove.setOnClickListener {
                container.removeView(row)
                holders.remove(holder)
                updateTotal()
                updateScrollHeight()
            }

            holders.add(holder)
            container.addView(row)
            updateTotal()
            updateScrollHeight()
        }

        entries.forEach { addRow(it) }

        btnAddRow.setOnClickListener {
            addRow(ScanEntry())
            updateScrollHeight()
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val valid = mutableListOf<Triple<ScanRowHolder, Double, String>>()
            var invalidCount = 0
            for (h in holders) {
                val amountText = ScanParser.toEnglishDigits(h.etAmount.text?.toString().orEmpty())
                    .replace(",", "").replace("৳", "").replace(" ", "").trim()
                val amount = amountText.toDoubleOrNull()
                val note = h.etNote.text?.toString()?.trim().orEmpty()
                if (amount == null || amount <= 0.0) {
                    if (note.isNotBlank()) invalidCount++
                    continue
                }
                valid.add(Triple(h, amount, note))
            }
            if (valid.isEmpty()) {
                Toast.makeText(this, R.string.scan_no_amount, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val now = Calendar.getInstance()
            val baseTime = now.timeInMillis
            valid.forEachIndexed { index, (h, amount, note) ->
                store.addTransaction(
                    Transaction(
                        id = baseTime + index,
                        accountId = selectedAccountId,
                        type = h.type,
                        amount = amount,
                        note = note,
                        timestamp = baseTime
                    )
                )
            }
            dialog.dismiss()
            refresh()
            Toast.makeText(
                this,
                getString(R.string.scan_saved_count, valid.size),
                Toast.LENGTH_SHORT
            ).show()
        }

        dialog.show()
    }

    // ---------------- Banglish -> Bangla typing ----------------

    private fun isBanglishEnabled(): Boolean =
        getSharedPreferences("hisab_prefs", MODE_PRIVATE).getBoolean("banglish_enabled", true)

    private fun setBanglishEnabled(enabled: Boolean) {
        getSharedPreferences("hisab_prefs", MODE_PRIVATE).edit()
            .putBoolean("banglish_enabled", enabled).apply()
    }

    /** Attach live Banglish->Bangla transliteration to a note/person/name field. */
    private fun attachBanglish(editText: EditText) {
        editText.addTextChangedListener(BanglishTextWatcher { isBanglishEnabled() })
    }

    private fun bindBanglishToggle(btn: MaterialButton) {
        fun render() {
            val on = isBanglishEnabled()
            btn.text = getString(if (on) R.string.banglish_on else R.string.banglish_off)
            btn.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, if (on) R.color.green_light else android.R.color.transparent)
            )
            btn.setTextColor(
                ContextCompat.getColor(this, if (on) R.color.green_dark else R.color.gray_text)
            )
        }
        render()
        btn.setOnClickListener {
            setBanglishEnabled(!isBanglishEnabled())
            render()
        }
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

        attachBanglish(etName)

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
            refreshTransactionsOnly()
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
        val account = accounts.find { it.id == selectedAccountId } ?: accounts.firstOrNull() ?: return
        val txs = store.transactionsFor(account.id)
        val file = ExcelExporter.export(this, account, txs, store.debtsFor(account.id))
        if (file != null) {
            Toast.makeText(this, R.string.export_success, Toast.LENGTH_SHORT).show()
            ExcelExporter.share(this, file)
        } else {
            Toast.makeText(this, R.string.export_fail, Toast.LENGTH_SHORT).show()
        }
    }

    private fun maybePromptGoogleSignIn() {
        val backup = driveBackup ?: return
        val prefs = getSharedPreferences("hisab_prefs", MODE_PRIVATE)
        val prompted = prefs.getBoolean("backup_prompted", false)
        if (prompted || backup.isSignedIn()) return
        prefs.edit().putBoolean("backup_prompted", true).apply()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_prompt_title)
            .setMessage(R.string.backup_prompt_msg)
            .setNegativeButton(R.string.not_now, null)
            .setPositiveButton(R.string.sign_in) { _, _ ->
                signInLauncher.launch(backup.getSignInIntent())
            }
            .show()
    }

    private fun maybePromptRestore() {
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
        val backup = driveBackup
        if (backup == null || !backup.isSignedIn()) {
            Toast.makeText(this, R.string.sign_in_first, Toast.LENGTH_SHORT).show()
            driveBackup?.let { signInLauncher.launch(it.getSignInIntent()) }
            return
        }
        val json = store.exportJson().ifBlank { "{\"accounts\":[],\"transactions\":[]}" }
        Toast.makeText(this, "ব্যাকআপ হচ্ছে...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val result = backup.backup(json)
            if (result.isSuccess) {
                Toast.makeText(this@MainActivity, R.string.backup_success, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@MainActivity, getString(R.string.backup_fail) + ": " + (result.exceptionOrNull()?.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun restoreFromDrive() {
        val backup = driveBackup
        if (backup == null || !backup.isSignedIn()) {
            Toast.makeText(this, R.string.sign_in_first, Toast.LENGTH_SHORT).show()
            driveBackup?.let { signInLauncher.launch(it.getSignInIntent()) }
            return
        }
        Toast.makeText(this, "রিস্টোর হচ্ছে...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val result = backup.restore()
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

    // ---------------- OTA Update ----------------

    private fun checkForUpdatesSilently() {
        lifecycleScope.launch {
            val result = UpdateManager.check()
            result.onSuccess { manifest ->
                if (manifest != null && !isFinishing) showUpdateDialog(manifest)
            }
        }
    }

    private fun checkForUpdatesManually() {
        Toast.makeText(this, "আপডেট খোঁজা হচ্ছে...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val result = UpdateManager.check()
            result.onSuccess { manifest ->
                if (manifest != null) {
                    showUpdateDialog(manifest)
                } else {
                    Toast.makeText(this@MainActivity, "আপনি সর্বশেষ ভার্সন ব্যবহার করছেন", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { e ->
                Toast.makeText(this@MainActivity, "আপডেট চেক ব্যর্থ: ${e.message ?: "নেটওয়ার্ক সমস্যা"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showUpdateDialog(manifest: UpdateManager.Manifest) {
        val msg = buildString {
            append("নতুন ভার্সন ${manifest.versionName} উপলব্ধ!\n")
            if (manifest.changelog.isNotBlank()) {
                append("\n")
                append(manifest.changelog)
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("আপডেট উপলব্ধ")
            .setMessage(msg)
            .setNegativeButton(R.string.not_now, null)
            .setPositiveButton(R.string.update_now) { _, _ ->
                if (!UpdateManager.canInstall(this)) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("ইনস্টল পারমিশন প্রয়োজন")
                        .setMessage("এই ফোনে APK ইনস্টল করতে Settings-এ অনুমতি দিতে হবে।")
                        .setNegativeButton(R.string.not_now, null)
                        .setPositiveButton("Settings") { _, _ ->
                            UpdateManager.openUnknownSourcesSettings(this)
                        }
                        .show()
                }
                UpdateManager.downloadAndInstall(this, manifest)
            }
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_settings -> { showSettingsDialog(); true }
            else -> super.onOptionsItemSelected(item)
        }
    }
}
