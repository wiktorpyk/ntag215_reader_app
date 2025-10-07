# Selectable Text with Page Numbers - Implementation

## Overview

The hex data display in Read mode has been completely redesigned for better usability:
- ✅ Replaced input box with selectable Text component
- ✅ Added page numbers for easy reference
- ✅ Page numbers excluded from copy operations
- ✅ Better visual presentation

## Changes Made

### 1. New Display Function

Added `byteArrayToHexStringWithPages()` in `Ntag215Handler.kt`:

```kotlin
fun byteArrayToHexStringWithPages(bytes: ByteArray): String {
    // Format: "  0: 04 6E 8A 32"
    // Each line = 1 page (4 bytes)
}
```

**Format:**
- Page number on left (e.g., `  0:`)
- 4 bytes of hex data (1 page)
- Consistent spacing for alignment

**Example output:**
```
  0: 04 6E 8A 32
  1: 1A 3C 80 AA
  2: BB CC DD EE
  3: FF 00 11 22
  4: 33 44 55 66
...
133: FF FF FF FF
134: 80 80 00 00
```

### 2. Selectable Text Component

Replaced `OutlinedTextField` with `SelectionContainer` + `Text`:

**Before:**
```kotlin
OutlinedTextField(
    value = hexData,
    readOnly = true,
    enabled = false  // Gray text, hard to select
)
```

**After:**
```kotlin
SelectionContainer {
    Text(
        text = hexData,
        style = MaterialTheme.typography.bodySmall.copy(
            fontFamily = FontFamily.Monospace
        )
    )
}
```

**Benefits:**
- ✅ Fully selectable text
- ✅ Native text selection behavior
- ✅ Clear, readable appearance
- ✅ Better scrolling performance

### 3. Smart Copy Functions

Updated copy buttons to strip page numbers:

```kotlin
// Strip page numbers (everything before and including ": ")
val hexOnly = hexData.lines()
    .joinToString("\n") { line ->
        val colonIndex = line.indexOf(": ")
        if (colonIndex >= 0) {
            line.substring(colonIndex + 2)  // Skip ": "
        } else {
            line
        }
    }
```

**Result:**
- User sees page numbers in display
- Copy buttons export clean hex data only
- Base64 conversion works correctly

### 4. Conditional Display

```kotlin
if (selectedTab == 0 && hexData.isNotEmpty()) {
    // Show selectable text with page numbers
} else {
    // Show editable text field (for write mode)
}
```

**Read Mode:**
- Card with selectable text
- Page numbers visible
- Scrollable view

**Write Mode:**
- Standard text input
- No page numbers
- Editable

## Visual Layout

### Read Mode Display

```
┌─────────────────────────────────────────────────┐
│ Hex Data (with page numbers)                    │
│                                                  │
│ ┌─────────────────────────────────────────────┐ │
│ │   0: 04 6E 8A 32                            │ │
│ │   1: 1A 3C 80 AA                            │ │
│ │   2: BB CC DD EE                            │ │
│ │   3: FF 00 11 22                            │ │
│ │   4: 33 44 55 66                            │ │
│ │         ...                                  │ │
│ │ 133: FF FF FF FF                            │ │
│ │ 134: 80 80 00 00                            │ │
│ └─────────────────────────────────────────────┘ │
│                                                  │
│  [Copy Hex]        [Copy Base64]                │
└─────────────────────────────────────────────────┘
```

### Page Number Format

| Page | Format | Example |
|------|--------|---------|
| 0 | `  0: ` | Single/double space padding |
| 9 | `  9: ` | Aligned with above |
| 10 | ` 10: ` | Consistent spacing |
| 133 | `133: ` | Password page |
| 134 | `134: ` | PACK page |

**Width:** Fixed 5 characters for page numbers (e.g., `"  0: "` or `"134: "`)

## User Experience

### Text Selection

Users can now:
1. **Click and drag** to select text
2. **Double-click** to select a word (e.g., one hex byte)
3. **Triple-click** to select entire line
4. **Long press** on mobile for selection handles
5. **Copy** directly from selection menu

### Page Reference

Easy to identify data location:
- "Page 10 data starts at line showing '  8- 11:'"
- "Password is at page 133, look for '132-135:' line"
- "User data starts at '  4-  7:' line"

### Copy Behavior

| Action | Result |
|--------|--------|
| Manual selection + Copy | Includes page numbers if selected |
| "Copy Hex" button | Clean hex only, no page numbers |
| "Copy Base64" button | Converts clean hex to Base64 |

## Technical Details

### Page Calculation

```kotlin
// 1 page per line, 4 bytes per page
val pageNumber = i / 4  // i = byte index

// Example:
// Byte 0-3   → Page 0
// Byte 4-7   → Page 1
// Byte 8-11  → Page 2
// Byte 12-15 → Page 3
```

### Memory Map Reference

With page numbers visible, users can easily locate:

| Page | Description | Line Number |
|------|-------------|-------------|
| 0 | UID byte 0-2, BCC0 | Line 1 |
| 1 | UID byte 3-6 | Line 2 |
| 2 | BCC1, Internal | Line 3 |
| 3 | Lock bytes | Line 4 |
| 4 | User data start | Line 5 |
| 130 | Dynamic lock | Line 131 |
| 131 | RFUI | Line 132 |
| 132 | Config | Line 133 |
| 133 | Password (PWD) | Line 134 |
| 134 | PACK + RFUI | Line 135 |

### SelectionContainer Behavior

**Properties:**
- Enables text selection within its content
- Works with any Text composable
- Provides native selection UI
- Supports copy to clipboard

**Performance:**
- Better than TextField for read-only content
- No input handling overhead
- Smooth scrolling for large data

## Examples

### Example 1: NTAG215 Standard Layout

```
  0: 04 6E 8A 32
  1: 1A 3C 80 AA
  2: BB CC DD EE
  3: FF 00 11 22
  4: 00 00 00 00
  5: 00 00 00 00
...
130: 00 00 00 00
131: 00 00 00 00
132: 00 00 00 00
133: FF FF FF FF
134: 80 80 00 00
```

### Example 2: Selecting Specific Data

User wants byte at page 10:
1. Look for line starting with " 10:"
2. That line shows page 10 (4 bytes)
3. Select the bytes you need

### Example 3: Copy for External Tool

1. Click "Copy Hex" button
2. Paste into hex editor
3. Data appears without page numbers:
```
04 6E 8A 32
1A 3C 80 AA
BB CC DD EE
FF 00 11 22
00 00 00 00
...
```

## Advantages

### Over TextField:
1. **Better Performance** - Text is lighter than TextField
2. **Native Selection** - Standard text selection behavior
3. **Clearer Display** - No input box borders/padding
4. **Better Scrolling** - Smoother for large content

### Over Plain Text:
1. **Selectable** - Can copy specific portions
2. **Context Menu** - Native copy/select menu
3. **Accessibility** - Proper text semantics

### Page Numbers:
1. **Quick Reference** - Know which page you're looking at
2. **Debugging** - Easy to communicate "check page 133"
3. **Documentation** - Matches NTAG215 specs
4. **Navigation** - Find data locations quickly

## Edge Cases Handled

### 1. Partial Last Line
If data isn't multiple of 4 bytes:
```kotlin
val endIndex = minOf(i + bytesPerPage, bytes.size)
```
Last page might have fewer than 4 bytes, but still correctly formatted.

### 2. Empty Data
When `hexData.isEmpty()`:
- Shows placeholder text field
- No page numbers displayed
- Prevents empty Card from showing

### 3. Write Mode
When `selectedTab == 1`:
- Uses standard TextField
- No page numbers
- User can paste any format

### 4. Copy with Page Numbers
If user manually selects and copies:
- Page numbers are included in clipboard
- User can strip manually if needed
- But buttons provide clean copy

## Testing Scenarios

### Scenario 1: Read Full Tag
1. Read NTAG215 tag
2. Data appears with page numbers
3. Scroll through all 135 lines (one per page)
4. Select any text → selection works
5. Click "Copy Hex" → clean hex in clipboard

### Scenario 2: Find Specific Page
1. Need to check page 133 (password)
2. Scroll to bottom
3. Find line "133:"
4. Read the 4 bytes on that line
5. Select if needed

### Scenario 3: Compare with Spec
1. Read tag
2. Open NTAG215 datasheet
3. Datasheet says "Page 10 should be X"
4. Find line " 10:"
5. Compare the 4 bytes

## Future Enhancements

Possible improvements:
- [ ] Clickable page numbers to jump to page
- [ ] Highlight specific page ranges
- [ ] Color coding by memory region (UID/User/Config)
- [ ] Search by page number
- [ ] Export with/without page numbers option
- [ ] Diff view to compare two tags

## Summary

The new display provides:
- ✅ **Better UX**: Selectable text instead of grayed input
- ✅ **Page Numbers**: Easy reference without cluttering copy
- ✅ **Clean Data**: Smart stripping for exports
- ✅ **Performance**: Lighter than TextField
- ✅ **Accessibility**: Native text selection

Perfect for both casual users (easy to read) and advanced users (precise page reference).
