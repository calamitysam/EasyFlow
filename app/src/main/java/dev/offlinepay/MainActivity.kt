package dev.offlinepay

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.*
import androidx.activity.ComponentActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class MainActivity : ComponentActivity() {
    private lateinit var to: EditText
    private lateinit var amount: EditText
    private lateinit var payee: TextView

    private val scanner = registerForActivityResult(ScanContract()) { scan ->
        val uri = Uri.parse(scan.contents ?: return@registerForActivityResult)
        val id = if (uri.scheme == "upi" && uri.host == "pay") uri.getQueryParameter("pa") else null
        if (id == null) { say("That isn't a UPI payment QR."); return@registerForActivityResult }
        to.setText(id)
        amount.setText(uri.getQueryParameter("am") ?: "")
        payee.text = "QR says: ${uri.getQueryParameter("pn") ?: "no name"}"
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        page.addView(TextView(this).apply { text = "EasyFlow V2"; textSize = 34f })
        fun button(label: String, action: () -> Unit) = page.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } })
        button("Scan QR") { scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false)) }
        payee = TextView(this); page.addView(payee)
        to = EditText(this).apply { hint = "Phone number or UPI ID"; inputType = InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_CLASS_TEXT }
        amount = EditText(this).apply { hint = "Amount (₹)"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        page.addView(to); page.addView(amount)
        button("Pay") { confirm() }
        button("Check balance") { run(Flow.balance()) }
        button("Turn on menu filling") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        setContentView(ScrollView(this).apply { addView(page) })
        requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 1)
    }

    override fun onResume() {
        super.onResume()
        UssdService.result?.let { say(it); UssdService.result = null }
    }

    private fun confirm() {
        val id = to.text.toString().trim()
        val value = amount.text.toString().trim()
        val number = value.toDoubleOrNull()
        val validId = id.matches(Regex("\\d{10}|[\\w.\\-]+@[\\w.\\-]+"))
        if (!validId || number == null || number <= 0 || number > 5000) { say("Enter a 10-digit number or UPI ID, and an amount up to ₹5,000."); return }
        AlertDialog.Builder(this).setTitle("Pay ₹$value?").setMessage("To $id")
            .setPositiveButton("Pay") { _, _ -> run(Flow.pay(id, value)) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun run(flow: List<Step>) {
        val service = UssdService.instance ?: return say("Turn on menu filling first.")
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return say("Allow phone calls in app settings.")
        service.start(flow)
        startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:*99%23")))
    }

    private fun say(message: String) { AlertDialog.Builder(this).setMessage(message).setPositiveButton("OK", null).show() }
}
