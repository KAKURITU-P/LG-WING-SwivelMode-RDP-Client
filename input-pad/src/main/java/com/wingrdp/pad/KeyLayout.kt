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

    // ---- 通常レイヤー（Gboard 配置準拠）----
    // spacer（scancode < 0）は描画・入力なしの余白

    /** 行 1（10 キー）: 数字のみ */
    val rowNumber = listOf(
        KeyDef("1", 0x02), KeyDef("2", 0x03), KeyDef("3", 0x04),
        KeyDef("4", 0x05), KeyDef("5", 0x06), KeyDef("6", 0x07),
        KeyDef("7", 0x08), KeyDef("8", 0x09), KeyDef("9", 0x0A),
        KeyDef("0", 0x0B),
    )

    /** 行 2（10 キー）: 英字（長押しで記号、Gboard 割当準拠） */
    val rowQ = listOf(
        KeyDef("Q", 0x10, symLabel = "%", symSc = 0x06, symShift = true),
        KeyDef("W", 0x11, symLabel = "￥", symSc = 0x7D),
        KeyDef("E", 0x12, symLabel = "|", symSc = 0x7D, symShift = true),
        KeyDef("R", 0x13, symLabel = "^", symSc = 0x0D),
        KeyDef("T", 0x14, symLabel = "[", symSc = 0x1B),
        KeyDef("Y", 0x15, symLabel = "]", symSc = 0x2B),
        KeyDef("U", 0x16, symLabel = "<", symSc = 0x33, symShift = true),
        KeyDef("I", 0x17, symLabel = ">", symSc = 0x34, symShift = true),
        KeyDef("O", 0x18, symLabel = "{", symSc = 0x1B, symShift = true),
        KeyDef("P", 0x19, symLabel = "}", symSc = 0x2B, symShift = true),
    )

    /** 行 3（spacer + 9 キー + spacer）: 英字（長押しで記号） */
    val rowA = listOf(
        KeyDef("", -1, 0.9f),
        KeyDef("A", 0x1E, symLabel = "@", symSc = 0x1A),
        KeyDef("S", 0x1F, symLabel = "#", symSc = 0x04, symShift = true),
        KeyDef("D", 0x20, symLabel = "$", symSc = 0x05, symShift = true),
        KeyDef("F", 0x21, symLabel = "-", symSc = 0x0C),
        KeyDef("G", 0x22, symLabel = "&", symSc = 0x07, symShift = true),
        KeyDef("H", 0x23, symLabel = "_", symSc = 0x0D, symShift = true),
        KeyDef("J", 0x24, symLabel = "+", symSc = 0x0C, symShift = true),
        KeyDef("K", 0x25, symLabel = "(", symSc = 0x09, symShift = true),
        KeyDef("L", 0x26, symLabel = ")", symSc = 0x0A, symShift = true),
        KeyDef("", -1, 0.9f),
    )

    /** 行 4（9 キー）: Shift + 英字（長押しで記号）+ BS */
    val rowZ = listOf(
        KeyDef("Shift", 0x2A, 1.5f, isModifier = true),
        KeyDef("Z", 0x2C),
        KeyDef("X", 0x2D, symLabel = "\"", symSc = 0x03, symShift = true),
        KeyDef("C", 0x2E),
        KeyDef("V", 0x2F, symLabel = ":", symSc = 0x28),
        KeyDef("B", 0x30, symLabel = ";", symSc = 0x27),
        KeyDef("N", 0x31, symLabel = "!", symSc = 0x02, symShift = true),
        KeyDef("M", 0x32, symLabel = "?", symSc = 0x35, symShift = true),
        KeyDef("BS", 0x0E, 1.5f),
    )

    /** 行 5（5 キー）: Ctrl + , + Space + . + Ent（?123→Ctrl、QWERTY→Space、↵→Ent） */
    val rowBottom = listOf(
        KeyDef("Ctrl", 0x1D, 1.4f, isModifier = true),
        KeyDef(",", 0x33, 1.0f),
        KeyDef("Space", 0x39, 3.0f),
        KeyDef(".", 0x34, 1.0f),
        KeyDef("Ent", 0x1C, 1.5f),
    )

    // ---- Fn レイヤー（RDP 用キー集約: F 群／矢印／ショートカット）----

    /** 行 1（10 キー）: Esc + F1〜F9 */
    val fnRowNumber = listOf(
        KeyDef("Esc", 0x01),
        KeyDef("F1", 0x3B), KeyDef("F2", 0x3C), KeyDef("F3", 0x3D),
        KeyDef("F4", 0x3E), KeyDef("F5", 0x3F), KeyDef("F6", 0x40),
        KeyDef("F7", 0x41), KeyDef("F8", 0x42), KeyDef("F9", 0x43),
    )

    /** 行 2（10 キー）: F10〜F12 + 修飾 + Tab + 編集 + 矢印（2） */
    val fnRowQ = listOf(
        KeyDef("F10", 0x44), KeyDef("F11", 0x57), KeyDef("F12", 0x58),
        KeyDef("Win", 0x5B, isModifier = true), KeyDef("Alt", 0x38, isModifier = true),
        KeyDef("Caps", 0x3A), KeyDef("Tab", 0x0F),
        KeyDef("←", 0x4B), KeyDef("↑", 0x48), KeyDef("↓", 0x50),
    )

    /** 行 3（spacer + 9 キー + spacer）: 矢印 + 編集キー群 */
    val fnRowA = listOf(
        KeyDef("", -1, 0.9f),
        KeyDef("→", 0x4D), KeyDef("Del", 0x53), KeyDef("Ins", 0x52),
        KeyDef("Home", 0x47), KeyDef("End", 0x4F), KeyDef("PgUp", 0x49), KeyDef("PgDn", 0x51),
        KeyDef("BS", 0x0E), KeyDef("Esc", 0x01),
        KeyDef("", -1, 0.9f),
    )

    /** 行 4（9 キー）: 修飾・入力キーの利便配置 */
    val fnRowZ = listOf(
        KeyDef("Shift", 0x2A, 1.5f, isModifier = true),
        KeyDef("Win", 0x5B, isModifier = true),
        KeyDef("Ctrl", 0x1D, isModifier = true),
        KeyDef("Alt", 0x38, isModifier = true),
        KeyDef("Space", 0x39),
        KeyDef("Ent", 0x1C),
        KeyDef("BS", 0x0E),
        KeyDef("Esc", 0x01),
        KeyDef("Tab", 0x0F),
    )

    /** 行 5（5 キー）: 通常と同じ */
    val fnRowBottom = listOf(
        KeyDef("Ctrl", 0x1D, 1.4f, isModifier = true),
        KeyDef(",", 0x33, 1.0f),
        KeyDef("Space", 0x39, 3.0f),
        KeyDef(".", 0x34, 1.0f),
        KeyDef("Ent", 0x1C, 1.5f),
    )

    fun rows(fnMode: Boolean): List<List<KeyDef>> = if (fnMode) {
        listOf(fnRowNumber, fnRowQ, fnRowA, fnRowZ, fnRowBottom)
    } else {
        listOf(rowNumber, rowQ, rowA, rowZ, rowBottom)
    }
}
