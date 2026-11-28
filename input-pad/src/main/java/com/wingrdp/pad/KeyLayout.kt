package com.wingrdp.pad

/** 修飾キーの押下状態（sticky: タップで固定、通常キー押下で解除） */
data class Mods(
    var ctrl: Boolean = false,
    var shift: Boolean = false,
    var alt: Boolean = false,
    var win: Boolean = false,
) {
    fun any() = ctrl || shift || alt || win
    fun clear() { ctrl = false; shift = false; alt = false; win = false }
}

data class KeyDef(
    val label: String,
    val scancode: Int,
    val weight: Float = 1f,
    val isModifier: Boolean = false,
    val isFnToggle: Boolean = false,
    /** 長押しで入力される記号（左上に副ラベル表示） */
    val symLabel: String? = null,
    val symSc: Int = 0,
    val symShift: Boolean = false,
)

/**
 * JIS 配列（Windows Set-1 スキャンコード）。
 * 日本語変換はリモート側の IME が担うため、パッドは物理キーボードの
 * スキャンコードを送るだけ。Fn レイヤーでファンクション/編集キーを提供する。
 */
object KeyLayout {

    // Fn レイヤーで使用する拡張キー（E0 プレフィックスが必要な集合）
    val EXT_KEYS = setOf(
        0x47, 0x48, 0x49, 0x4B, 0x4D, 0x4F, 0x50, 0x51, 0x52, 0x53,
        0x5B, 0x5C, 0x5D,
    )

    // ---- 通常レイヤー（Gboard 風本体 + 左端縦列 半/全/Tab/Ctrl/Shift）----
    // spacer（scancode < 0）は描画・入力なしの余白

    /** 行 1（11 キー）: 半角/全角 + 数字段（記号 - ^ ￥ は長押しで入力） */
    val rowNumber = listOf(
        KeyDef("半/全", 0x29, 1.4f),
        KeyDef("1", 0x02), KeyDef("2", 0x03), KeyDef("3", 0x04),
        KeyDef("4", 0x05), KeyDef("5", 0x06), KeyDef("6", 0x07),
        KeyDef("7", 0x08), KeyDef("8", 0x09), KeyDef("9", 0x0A),
        KeyDef("0", 0x0B),
    )

    /** 行 2（11 キー）: TAB + 英字（長押しで記号） */
    val rowQ = listOf(
        KeyDef("Tab", 0x0F, 1.5f),
        KeyDef("Q", 0x10, 1.2f, symLabel = "%", symSc = 0x06, symShift = true),
        KeyDef("W", 0x11, 1.2f, symLabel = "￥", symSc = 0x7D),
        KeyDef("E", 0x12, 1.2f, symLabel = "|", symSc = 0x7D, symShift = true),
        KeyDef("R", 0x13, 1.2f, symLabel = "^", symSc = 0x0D),
        KeyDef("T", 0x14, 1.2f, symLabel = "[", symSc = 0x1B),
        KeyDef("Y", 0x15, 1.2f, symLabel = "]", symSc = 0x2B),
        KeyDef("U", 0x16, 1.2f, symLabel = "<", symSc = 0x33, symShift = true),
        KeyDef("I", 0x17, 1.2f, symLabel = ">", symSc = 0x34, symShift = true),
        KeyDef("O", 0x18, 1.2f, symLabel = "{", symSc = 0x1B, symShift = true),
        KeyDef("P", 0x19, 1.2f, symLabel = "}", symSc = 0x2B, symShift = true),
    )

    /** 行 3（13 キー）: CTRL + 英字（長押しで記号）+ 記号 */
    val rowA = listOf(
        KeyDef("Ctrl", 0x1D, 1.4f, isModifier = true),
        KeyDef("A", 0x1E, 1.2f, symLabel = "@", symSc = 0x1A),
        KeyDef("S", 0x1F, 1.2f, symLabel = "#", symSc = 0x04, symShift = true),
        KeyDef("D", 0x20, 1.2f, symLabel = "$", symSc = 0x05, symShift = true),
        KeyDef("F", 0x21, 1.2f, symLabel = "_", symSc = 0x0D, symShift = true),
        KeyDef("G", 0x22, 1.2f, symLabel = "&", symSc = 0x07, symShift = true),
        KeyDef("H", 0x23, 1.2f, symLabel = "-", symSc = 0x0C),
        KeyDef("J", 0x24, 1.2f, symLabel = "(", symSc = 0x09, symShift = true),
        KeyDef("K", 0x25, 1.2f, symLabel = ")", symSc = 0x0A, symShift = true),
        KeyDef("L", 0x26, 1.2f, symLabel = "~", symSc = 0x0D, symShift = true),
        KeyDef(";", 0x27, 0.9f), KeyDef(":", 0x28, 0.9f),
    )

    /** 行 4（12 キー）: SHIFT + 英字（長押しで記号）+ 記号 + BS */
    val rowZ = listOf(
        KeyDef("Shift", 0x2A, 1.5f, isModifier = true),
        KeyDef("Z", 0x2C, 1.2f),
        KeyDef("X", 0x2D, 1.2f, symLabel = "\"", symSc = 0x03, symShift = true),
        KeyDef("C", 0x2E, 1.2f),
        KeyDef("V", 0x2F, 1.2f, symLabel = ":", symSc = 0x28),
        KeyDef("B", 0x30, 1.2f, symLabel = ";", symSc = 0x27),
        KeyDef("N", 0x31, 1.2f, symLabel = "!", symSc = 0x02, symShift = true),
        KeyDef("M", 0x32, 1.2f, symLabel = "?", symSc = 0x35, symShift = true),
        KeyDef(",", 0x33, 0.9f), KeyDef(".", 0x34, 0.9f), KeyDef("/", 0x35, 0.9f),
        KeyDef("BS", 0x0E, 1.5f),
    )

    /** 行 5（4 キー）: ALT + WIN + Space + Ent */
    val rowBottom = listOf(
        KeyDef("Alt", 0x38, 1.2f, isModifier = true),
        KeyDef("Win", 0x5B, 1.2f, isModifier = true),
        KeyDef("Space", 0x39, 3.5f),
        KeyDef("Ent", 0x1C, 1.5f),
    )

    // ---- Fn レイヤー（F 群／矢印／ショートカット。行構成は通常と同じ）----

    /** 行 1（11 キー）: Esc + F1〜F10 */
    val fnRowNumber = listOf(
        KeyDef("Esc", 0x01, 1.4f),
        KeyDef("F1", 0x3B), KeyDef("F2", 0x3C), KeyDef("F3", 0x3D),
        KeyDef("F4", 0x3E), KeyDef("F5", 0x3F), KeyDef("F6", 0x40),
        KeyDef("F7", 0x41), KeyDef("F8", 0x42), KeyDef("F9", 0x43),
        KeyDef("F10", 0x44),
    )

    /** 行 2（11 キー）: F11/F12 + 修飾 + 矢印 + 編集 */
    val fnRowQ = listOf(
        KeyDef("F11", 0x57, 1.5f), KeyDef("F12", 0x58),
        KeyDef("Win", 0x5B, isModifier = true), KeyDef("Alt", 0x38, isModifier = true),
        KeyDef("←", 0x4B), KeyDef("↑", 0x48), KeyDef("↓", 0x50), KeyDef("→", 0x4D),
        KeyDef("Del", 0x53), KeyDef("Ins", 0x52),
    )

    /** 行 3（13 キー）: Caps/Tab + 編集キー群 */
    val fnRowA = listOf(
        KeyDef("", -1, 0.9f),
        KeyDef("Caps", 0x3A, 1.2f), KeyDef("Tab", 0x0F, 1.2f),
        KeyDef("→", 0x4D),
        KeyDef("Del", 0x53), KeyDef("Ins", 0x52),
        KeyDef("Home", 0x47), KeyDef("End", 0x4F), KeyDef("PgUp", 0x49), KeyDef("PgDn", 0x51),
        KeyDef("BS", 0x0E), KeyDef("Esc", 0x01),
        KeyDef("", -1, 0.9f),
    )

    /** 行 4（12 キー）: 修飾・入力キーの利便配置 */
    val fnRowZ = listOf(
        KeyDef("Shift", 0x2A, 1.5f, isModifier = true),
        KeyDef("Win", 0x5B, isModifier = true),
        KeyDef("Ctrl", 0x1D, isModifier = true),
        KeyDef("Alt", 0x38, isModifier = true),
        KeyDef("Space", 0x39), KeyDef("Ent", 0x1C),
        KeyDef("BS", 0x0E), KeyDef("Esc", 0x01), KeyDef("Tab", 0x0F),
        KeyDef("F10", 0x44), KeyDef("F11", 0x57), KeyDef("F12", 0x58),
    )

    /** 行 5（4 キー）: 通常と同じ */
    val fnRowBottom = listOf(
        KeyDef("Alt", 0x38, 1.2f, isModifier = true),
        KeyDef("Win", 0x5B, 1.2f, isModifier = true),
        KeyDef("Space", 0x39, 3.5f),
        KeyDef("Ent", 0x1C, 1.5f),
    )

    fun rows(fnMode: Boolean): List<List<KeyDef>> = if (fnMode) {
        listOf(fnRowNumber, fnRowQ, fnRowA, fnRowZ, fnRowBottom)
    } else {
        listOf(rowNumber, rowQ, rowA, rowZ, rowBottom)
    }
}
