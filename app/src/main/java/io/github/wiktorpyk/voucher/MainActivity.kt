package io.github.wiktorpyk.voucher

import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.wiktorpyk.voucher.ui.theme.VoucherTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    companion object {
        private const val TAG = "MainActivity"
    }
    
    private var nfcAdapter: NfcAdapter? = null
    private var pendingIntent: PendingIntent? = null
    
    private var onTagDetected: ((Tag) -> Unit)? = null
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate called")
        
        // Initialize NFC
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        
        if (nfcAdapter == null) {
            Log.e(TAG, "NFC not supported on this device")
            Toast.makeText(this, "NFC not supported on this device", Toast.LENGTH_LONG).show()
        } else if (!nfcAdapter!!.isEnabled) {
            Log.w(TAG, "NFC is disabled")
            Toast.makeText(this, "Please enable NFC in settings", Toast.LENGTH_LONG).show()
        } else {
            Log.d(TAG, "NFC is available and enabled")
        }
        
        val intent = Intent(this, javaClass).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_MUTABLE
        )
        
        enableEdgeToEdge()
        setContent {
            VoucherTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    NfcReaderWriterScreen(
                        modifier = Modifier.padding(innerPadding),
                        onSetTagListener = { listener ->
                            onTagDetected = listener
                        }
                    )
                }
            }
        }
        
        // Handle intent if launched with NFC tag
        handleIntent(intent)
    }
    
    override fun onResume() {
        super.onResume()
        Log.d(TAG, "onResume - enabling foreground dispatch")
        nfcAdapter?.enableForegroundDispatch(this, pendingIntent, null, null)
    }
    
    override fun onPause() {
        super.onPause()
        Log.d(TAG, "onPause - disabling foreground dispatch")
        nfcAdapter?.disableForegroundDispatch(this)
    }
    
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Log.d(TAG, "onNewIntent - action: ${intent.action}")
        handleIntent(intent)
    }
    
    private fun handleIntent(intent: Intent) {
        Log.d(TAG, "handleIntent - action: ${intent.action}")
        
        // Handle all NFC intent types
        when (intent.action) {
            NfcAdapter.ACTION_TECH_DISCOVERED,
            NfcAdapter.ACTION_NDEF_DISCOVERED,
            NfcAdapter.ACTION_TAG_DISCOVERED -> {
                val tag = intent.getParcelableExtra<Tag>(NfcAdapter.EXTRA_TAG)
                tag?.let {
                    Log.d(TAG, "Tag detected - ID: ${it.id.contentToString()}")
                    Log.d(TAG, "Tag tech list: ${it.techList.contentToString()}")
                    onTagDetected?.invoke(it)
                } ?: Log.e(TAG, "Tag is null")
            }
            else -> {
                Log.d(TAG, "Intent action not NFC related: ${intent.action}")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NfcReaderWriterScreen(
    modifier: Modifier = Modifier,
    onSetTagListener: ((Tag) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    
    // 0 = Read, 1 = Bulk Write, 2 = Page Write
    var selectedTab by remember { mutableStateOf(0) }
    var password by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("Ready. Hold NFC tag near device...") }
    
    // Read/Bulk Write state
    var hexData by remember { mutableStateOf("") }
    
    // Page Write state
    var pageNumber by remember { mutableStateOf("4") }
    var pageData by remember { mutableStateOf("") }
    
    // Set up tag listener
    LaunchedEffect(selectedTab) {
        onSetTagListener { tag ->
            Log.d("NfcUI", "========== TAG DETECTED ==========")
            Log.d("NfcUI", "Tab: $selectedTab (0=Read, 1=BulkWrite, 2=PageWrite)")
            Log.d("NfcUI", "Password provided: ${password.isNotEmpty()}")
            
            scope.launch {
                isProcessing = true
                
                withContext(Dispatchers.IO) {
                    try {
                        when (selectedTab) {
                            0 -> { // Read mode
                                statusMessage = "Reading tag..."
                                Log.d("NfcUI", "Starting read operation...")
                                val pwd = if (password.isNotEmpty()) password else null
                                
                                // Read with timeout
                                val startTime = System.currentTimeMillis()
                                val data = withContext(Dispatchers.IO) {
                                    try {
                                        Ntag215Handler.readTag(tag, pwd)
                                    } catch (e: Exception) {
                                        Log.e("NfcUI", "Read timeout or tag lost: ${e.message}")
                                        null
                                    }
                                }
                                val readTime = System.currentTimeMillis() - startTime
                                
                                withContext(Dispatchers.Main) {
                                    if (data != null) {
                                        Log.d("NfcUI", "Read successful: ${data.size} bytes in ${readTime}ms")
                                        Log.v("NfcUI", "Read data (first 64 bytes): ${Ntag215Handler.byteArrayToHexString(data.take(64).toByteArray(), true, false)}")
                                        Log.v("NfcUI", "Full data:\n${Ntag215Handler.byteArrayToHexString(data, true, true)}")
                                        hexData = Ntag215Handler.byteArrayToHexStringWithPages(data)
                                        statusMessage = "Read ${data.size} bytes successfully in ${readTime}ms!"
                                    } else {
                                        Log.e("NfcUI", "Read failed")
                                        statusMessage = "Failed to read tag. Tag lost or check password if protected."
                                    }
                                    isProcessing = false
                                }
                            }
                            1 -> { // Bulk Write mode
                                statusMessage = "Writing tag..."
                                if (hexData.isEmpty()) {
                                    Log.w("NfcUI", "No data to write")
                                    withContext(Dispatchers.Main) {
                                        statusMessage = "No data to write!"
                                        isProcessing = false
                                    }
                                    return@withContext
                                }
                                
                                val dataBytes = try {
                                    Ntag215Handler.hexStringToByteArray(hexData)
                                } catch (e: Exception) {
                                    Log.e("NfcUI", "Invalid hex format: ${e.message}")
                                    withContext(Dispatchers.Main) {
                                        statusMessage = "Invalid hex data format!"
                                        isProcessing = false
                                    }
                                    return@withContext
                                }
                                
                                Log.d("NfcUI", "Starting bulk write operation: ${dataBytes.size} bytes")
                                val pwd = if (password.isNotEmpty()) password else null
                                val success = Ntag215Handler.writeTag(tag, dataBytes, pwd)
                                
                                withContext(Dispatchers.Main) {
                                    statusMessage = if (success) {
                                        Log.d("NfcUI", "Bulk write successful")
                                        "Written ${dataBytes.size} bytes successfully!"
                                    } else {
                                        Log.e("NfcUI", "Bulk write failed")
                                        "Failed to write tag. Check password if protected."
                                    }
                                    isProcessing = false
                                }
                            }
                            2 -> { // Page Write mode
                                statusMessage = "Writing page..."
                                if (pageData.isEmpty()) {
                                    Log.w("NfcUI", "No page data to write")
                                    withContext(Dispatchers.Main) {
                                        statusMessage = "No page data to write!"
                                        isProcessing = false
                                    }
                                    return@withContext
                                }
                                
                                val page = try {
                                    pageNumber.toInt()
                                } catch (e: Exception) {
                                    Log.e("NfcUI", "Invalid page number: ${e.message}")
                                    withContext(Dispatchers.Main) {
                                        statusMessage = "Invalid page number!"
                                        isProcessing = false
                                    }
                                    return@withContext
                                }
                                
                                val dataBytes = try {
                                    Ntag215Handler.hexStringToByteArray(pageData)
                                } catch (e: Exception) {
                                    Log.e("NfcUI", "Invalid hex format: ${e.message}")
                                    withContext(Dispatchers.Main) {
                                        statusMessage = "Invalid hex data format!"
                                        isProcessing = false
                                    }
                                    return@withContext
                                }
                                
                                if (dataBytes.size != 4) {
                                    Log.e("NfcUI", "Page data must be 4 bytes, got ${dataBytes.size}")
                                    withContext(Dispatchers.Main) {
                                        statusMessage = "Page data must be exactly 4 bytes (8 hex chars)!"
                                        isProcessing = false
                                    }
                                    return@withContext
                                }
                                
                                Log.d("NfcUI", "Starting page write: page=$page, data=${Ntag215Handler.byteArrayToHexString(dataBytes, true, false)}")
                                val pwd = if (password.isNotEmpty()) password else null
                                val success = Ntag215Handler.writeSinglePage(tag, page, dataBytes, pwd)
                                
                                withContext(Dispatchers.Main) {
                                    statusMessage = if (success) {
                                        Log.d("NfcUI", "Page write successful")
                                        "Page $page written successfully!"
                                    } else {
                                        Log.e("NfcUI", "Page write failed")
                                        "Failed to write page $page. Check page number and password."
                                    }
                                    isProcessing = false
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("NfcUI", "Exception during NFC operation", e)
                        withContext(Dispatchers.Main) {
                            statusMessage = "Error: ${e.message}"
                            isProcessing = false
                        }
                    }
                }
            }
        }
    }
    
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Title
        Text(
            text = "NTAG215 Reader/Writer",
            style = MaterialTheme.typography.headlineMedium
        )
        
        // Tab Selection
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { if (!isProcessing) selectedTab = 0 },
                text = { Text("Read") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { if (!isProcessing) selectedTab = 1 },
                text = { Text("Bulk Write") }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { if (!isProcessing) selectedTab = 2 },
                text = { Text("Page Write") }
            )
        }
        
        Spacer(modifier = Modifier.height(8.dp))
        
        // Password Field
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password (optional, 4 bytes hex)") },
            placeholder = { Text("e.g., FFFFFFFF") },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isProcessing,
            singleLine = true
        )
        
        // Status Message
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        ) {
            Row(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp
                    )
                }
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        
        // Content based on selected tab
        when (selectedTab) {
            0, 1 -> { // Read or Bulk Write
                if (selectedTab == 0 && hexData.isNotEmpty()) {
                    // Read mode - Display as selectable text with page numbers
                    Text(
                        text = "Hex Data (with page numbers)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 500.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        SelectionContainer {
                            Text(
                                text = hexData,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp)
                            )
                        }
                    }
                } else {
                    // Write mode or empty read - Use text field
                    OutlinedTextField(
                        value = hexData,
                        onValueChange = { hexData = it },
                        label = { Text(if (selectedTab == 0) "Hex Data (No data read yet)" else "Hex Data to Write") },
                        placeholder = { Text("Hex formatted data will appear here...") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 400.dp),
                        enabled = selectedTab == 1 && !isProcessing,
                        readOnly = selectedTab == 0,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }
                
                // Copy Buttons (for Read mode)
                if (selectedTab == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (hexData.isNotEmpty()) {
                                    // Strip page numbers (everything before and including ": ")
                                    val hexOnly = hexData.lines()
                                        .joinToString("\n") { line ->
                                            val colonIndex = line.indexOf(": ")
                                            if (colonIndex >= 0) {
                                                line.substring(colonIndex + 2)
                                            } else {
                                                line
                                            }
                                        }
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("hex", hexOnly)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "Hex copied to clipboard", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = hexData.isNotEmpty() && !isProcessing
                        ) {
                            Text("Copy Hex")
                        }
                        
                        Button(
                            onClick = {
                                if (hexData.isNotEmpty()) {
                                    try {
                                        // Strip page numbers before converting
                                        val hexOnly = hexData.lines()
                                            .joinToString("\n") { line ->
                                                val colonIndex = line.indexOf(": ")
                                                if (colonIndex >= 0) {
                                                    line.substring(colonIndex + 2)
                                                } else {
                                                    line
                                                }
                                            }
                                        val bytes = Ntag215Handler.hexStringToByteArray(hexOnly)
                                        val base64 = Ntag215Handler.byteArrayToBase64(bytes)
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val clip = ClipData.newPlainText("base64", base64)
                                        clipboard.setPrimaryClip(clip)
                                        Toast.makeText(context, "Base64 copied to clipboard", Toast.LENGTH_SHORT).show()
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Invalid hex format", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = hexData.isNotEmpty() && !isProcessing
                        ) {
                            Text("Copy Base64")
                        }
                    }
                }
                
                // Clear Button
                OutlinedButton(
                    onClick = {
                        hexData = ""
                        statusMessage = "Ready. Hold NFC tag near device..."
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = hexData.isNotEmpty() && !isProcessing
                ) {
                    Text("Clear Data")
                }
            }
            2 -> { // Page Write
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Write Single Page",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "⚠️ Pages 0-3 are usually locked. User data: pages 4-129. Config: 130-134.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                
                // Page Number Input
                OutlinedTextField(
                    value = pageNumber,
                    onValueChange = { pageNumber = it.filter { char -> char.isDigit() } },
                    label = { Text("Page Number (0-134)") },
                    placeholder = { Text("e.g., 4") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isProcessing,
                    singleLine = true
                )
                
                // Page Data Input (4 bytes / 8 hex chars)
                OutlinedTextField(
                    value = pageData,
                    onValueChange = { pageData = it },
                    label = { Text("Page Data (4 bytes = 8 hex chars)") },
                    placeholder = { Text("e.g., AABBCCDD") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isProcessing,
                    singleLine = true,
                    supportingText = {
                        val bytes = try {
                            Ntag215Handler.hexStringToByteArray(pageData).size
                        } catch (e: Exception) { 0 }
                        Text("${pageData.replace(" ", "").length / 2} bytes (need exactly 4)")
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.Monospace
                    )
                )
                
                // Quick Presets
                Text(
                    text = "Quick Presets:",
                    style = MaterialTheme.typography.labelMedium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { pageData = "00 00 00 00" },
                        modifier = Modifier.weight(1f),
                        enabled = !isProcessing
                    ) {
                        Text("Zeros", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(
                        onClick = { pageData = "FF FF FF FF" },
                        modifier = Modifier.weight(1f),
                        enabled = !isProcessing
                    ) {
                        Text("FFs", style = MaterialTheme.typography.bodySmall)
                    }
                }
                
                // Clear Button
                OutlinedButton(
                    onClick = {
                        pageNumber = "4"
                        pageData = ""
                        statusMessage = "Ready. Hold NFC tag near device..."
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isProcessing
                ) {
                    Text("Clear")
                }
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
    }
}