package io.github.wiktorpyk.voucher

import android.nfc.Tag
import android.nfc.tech.NfcA
import android.util.Log
import java.io.IOException

class Ntag215Handler {
    companion object {
        private const val TAG = "Ntag215Handler"
        private const val NTAG215_PAGES = 135
        private const val NTAG215_SIZE = NTAG215_PAGES * 4 // 540 bytes total
        private const val READ_TIMEOUT_MS = 5000 // 5 seconds timeout for read operations
        
        // NTAG215 commands
        private const val CMD_READ = 0x30.toByte()
        private const val CMD_WRITE = 0xA2.toByte()
        private const val CMD_PWD_AUTH = 0x1B.toByte()
        
        // Page addresses
        private const val PWD_PAGE = 0x85 // Page 133 - Password
        private const val PACK_PAGE = 0x86 // Page 134 - Password acknowledge
        
        /**
         * Read all data from NTAG215 tag
         */
        fun readTag(tag: Tag, password: String? = null): ByteArray? {
            val nfcA = NfcA.get(tag) ?: return null
            val startTime = System.currentTimeMillis()
            
            try {
                nfcA.connect()
                nfcA.timeout = 2000 // Set 2 second timeout for transceive operations
                Log.d(TAG, "Connected to tag, starting read operation")
                
                // If password is provided, authenticate first
                if (!password.isNullOrEmpty()) {
                    val pwdBytes = hexStringToByteArray(password)
                    if (pwdBytes.size == 4) {
                        if (!authenticateWithPassword(nfcA, pwdBytes)) {
                            Log.e(TAG, "Password authentication failed")
                            nfcA.close()
                            return null
                        }
                        Log.d(TAG, "Password authentication successful")
                    }
                }
                
                val data = ByteArray(NTAG215_SIZE)
                var offset = 0
                var failedPages = 0
                
                // Read all pages (0 to 134)
                for (page in 0 until NTAG215_PAGES) {
                    // Check timeout
                    if (System.currentTimeMillis() - startTime > READ_TIMEOUT_MS) {
                        Log.e(TAG, "Read operation timeout after ${System.currentTimeMillis() - startTime}ms at page $page")
                        nfcA.close()
                        return null
                    }
                    
                    try {
                        val response = readPage(nfcA, page)
                        if (response != null && response.size >= 4) {
                            System.arraycopy(response, 0, data, offset, 4)
                            offset += 4
                            
                            // Log progress every 25 pages
                            if ((page + 1) % 25 == 0) {
                                Log.d(TAG, "Read progress: ${page + 1}/$NTAG215_PAGES pages")
                            }
                        } else {
                            Log.w(TAG, "Failed to read page $page")
                            failedPages++
                            // Fill with zeros for failed pages
                            offset += 4
                            
                            // If too many consecutive failures, tag might be lost
                            if (failedPages > 5) {
                                Log.e(TAG, "Too many failed page reads ($failedPages), tag likely lost")
                                nfcA.close()
                                return null
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error reading page $page: ${e.message}")
                        failedPages++
                        offset += 4
                        
                        // If too many failures, abort
                        if (failedPages > 5) {
                            Log.e(TAG, "Too many errors, aborting read")
                            nfcA.close()
                            return null
                        }
                    }
                }
                
                val readTime = System.currentTimeMillis() - startTime
                Log.i(TAG, "Read completed: $NTAG215_PAGES pages in ${readTime}ms (failed: $failedPages)")
                
                nfcA.close()
                return data
                
            } catch (e: IOException) {
                Log.e(TAG, "Error reading tag: ${e.message}")
                try {
                    nfcA.close()
                } catch (e: IOException) {
                    // Ignore
                }
                return null
            }
        }
        
        /**
         * Write a single page to NTAG215 tag
         */
        fun writeSinglePage(tag: Tag, pageNumber: Int, pageData: ByteArray, password: String? = null): Boolean {
            if (pageNumber < 0 || pageNumber >= NTAG215_PAGES) {
                Log.e(TAG, "Invalid page number: $pageNumber (must be 0-134)")
                return false
            }
            
            if (pageData.size != 4) {
                Log.e(TAG, "Page data must be exactly 4 bytes, got ${pageData.size}")
                return false
            }
            
            val nfcA = NfcA.get(tag) ?: return false
            
            try {
                nfcA.connect()
                Log.d(TAG, "Writing page $pageNumber: ${byteArrayToHexString(pageData, true, false)}")
                
                // If password is provided, authenticate first
                if (!password.isNullOrEmpty()) {
                    val pwdBytes = hexStringToByteArray(password)
                    if (pwdBytes.size == 4) {
                        if (!authenticateWithPassword(nfcA, pwdBytes)) {
                            Log.e(TAG, "Password authentication failed")
                            nfcA.close()
                            return false
                        }
                    }
                }
                
                val success = writePage(nfcA, pageNumber, pageData)
                nfcA.close()
                
                if (success) {
                    Log.i(TAG, "Successfully wrote page $pageNumber")
                } else {
                    Log.e(TAG, "Failed to write page $pageNumber")
                }
                
                return success
                
            } catch (e: IOException) {
                Log.e(TAG, "Error writing page $pageNumber: ${e.message}")
                try {
                    nfcA.close()
                } catch (e: IOException) {
                    // Ignore
                }
                return false
            }
        }
        
        /**
         * Write data to NTAG215 tag
         */
        fun writeTag(tag: Tag, data: ByteArray, password: String? = null): Boolean {
            val nfcA = NfcA.get(tag) ?: return false
            
            if (data.size > NTAG215_SIZE) {
                Log.e(TAG, "Data too large: ${data.size} bytes (max $NTAG215_SIZE)")
                return false
            }
            
            try {
                nfcA.connect()
                
                // If password is provided, authenticate first
                if (!password.isNullOrEmpty()) {
                    val pwdBytes = hexStringToByteArray(password)
                    if (pwdBytes.size == 4) {
                        if (!authenticateWithPassword(nfcA, pwdBytes)) {
                            Log.e(TAG, "Password authentication failed")
                            nfcA.close()
                            return false
                        }
                    }
                }
                
                // Write data starting from page 4 (pages 0-3 are usually locked)
                // You can adjust this based on your needs
                val startPage = 4
                val endPage = minOf(startPage + (data.size / 4), NTAG215_PAGES)
                
                for (page in startPage until endPage) {
                    val offset = (page - startPage) * 4
                    if (offset + 4 <= data.size) {
                        val pageData = data.copyOfRange(offset, offset + 4)
                        if (!writePage(nfcA, page, pageData)) {
                            Log.e(TAG, "Failed to write page $page")
                            nfcA.close()
                            return false
                        }
                    }
                }
                
                nfcA.close()
                return true
                
            } catch (e: IOException) {
                Log.e(TAG, "Error writing tag: ${e.message}")
                try {
                    nfcA.close()
                } catch (e: IOException) {
                    // Ignore
                }
                return false
            }
        }
        
        /**
         * Authenticate with password
         */
        private fun authenticateWithPassword(nfcA: NfcA, password: ByteArray): Boolean {
            try {
                val cmd = ByteArray(5)
                cmd[0] = CMD_PWD_AUTH
                System.arraycopy(password, 0, cmd, 1, 4)
                
                val response = nfcA.transceive(cmd)
                // PACK response should be 2 bytes
                return response != null && response.size >= 2
            } catch (e: Exception) {
                Log.e(TAG, "Authentication error: ${e.message}")
                return false
            }
        }
        
        /**
         * Read a single page (4 bytes)
         */
        private fun readPage(nfcA: NfcA, page: Int): ByteArray? {
            try {
                val cmd = ByteArray(2)
                cmd[0] = CMD_READ
                cmd[1] = page.toByte()
                
                return nfcA.transceive(cmd)
            } catch (e: Exception) {
                Log.e(TAG, "Read page error: ${e.message}")
                return null
            }
        }
        
        /**
         * Write a single page (4 bytes)
         */
        private fun writePage(nfcA: NfcA, page: Int, data: ByteArray): Boolean {
            if (data.size != 4) {
                Log.e(TAG, "Page data must be exactly 4 bytes")
                return false
            }
            
            try {
                val cmd = ByteArray(6)
                cmd[0] = CMD_WRITE
                cmd[1] = page.toByte()
                System.arraycopy(data, 0, cmd, 2, 4)
                
                val response = nfcA.transceive(cmd)
                // ACK response should be 0x0A
                return response != null && response.isNotEmpty() && response[0] == 0x0A.toByte()
            } catch (e: Exception) {
                Log.e(TAG, "Write page error: ${e.message}")
                return false
            }
        }
        
        /**
         * Convert hex string to byte array
         */
        fun hexStringToByteArray(hex: String): ByteArray {
            val cleaned = hex.replace(" ", "").replace("\n", "").replace("\r", "")
            val len = cleaned.length
            val data = ByteArray(len / 2)
            
            for (i in 0 until len step 2) {
                data[i / 2] = ((Character.digit(cleaned[i], 16) shl 4) +
                        Character.digit(cleaned[i + 1], 16)).toByte()
            }
            
            return data
        }
        
        /**
         * Convert byte array to hex string with formatting
         */
        fun byteArrayToHexString(bytes: ByteArray, addSpaces: Boolean = true, addNewlines: Boolean = true): String {
            val builder = StringBuilder()
            
            for (i in bytes.indices) {
                builder.append(String.format("%02X", bytes[i]))
                
                if (addSpaces && i < bytes.size - 1) {
                    builder.append(" ")
                }
                
                if (addNewlines && (i + 1) % 16 == 0 && i < bytes.size - 1) {
                    builder.append("\n")
                }
            }
            
            return builder.toString()
        }
        
        /**
         * Convert byte array to hex string with page numbers
         * Each line represents 1 page (4 bytes)
         */
        fun byteArrayToHexStringWithPages(bytes: ByteArray): String {
            val builder = StringBuilder()
            val bytesPerPage = 4 // 1 page = 4 bytes
            
            for (i in bytes.indices step bytesPerPage) {
                val pageNumber = i / 4 // Calculate page number
                val endIndex = minOf(i + bytesPerPage, bytes.size)
                
                // Format page number (e.g., "  0: " or "133: ")
                builder.append(String.format("%3d: ", pageNumber))
                
                // Add hex bytes for this page
                for (j in i until endIndex) {
                    builder.append(String.format("%02X", bytes[j]))
                    if (j < endIndex - 1) {
                        builder.append(" ")
                    }
                }
                
                if (endIndex < bytes.size) {
                    builder.append("\n")
                }
            }
            
            return builder.toString()
        }
        
        /**
         * Convert byte array to Base64
         */
        fun byteArrayToBase64(bytes: ByteArray): String {
            return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        }
    }
}
