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

    // ---- 通常レイヤー（記号は狭く変則配置し、ローマ字キーを広く）----

    /** 1行目（15 キー）: 半角/全角, 数字段, 記号群（狭）, BS */
    val rowNumber = listOf(
        KeyDef("半/全", 0x29, 1.4f),
        KeyDef("1", 0x02, 1.0f), KeyDef("2", 0x03, 1.0f), KeyDef("3", 0x04, 1.0f),
        KeyDef("4", 0x05, 1.0f), KeyDef("5", 0x06, 1.0f), KeyDef("6", 0x07, 1.0f),
        KeyDef("7", 0x08, 1.0f), KeyDef("8", 0x09, 1.0f), KeyDef("9", 0x0A, 1.0f),
        KeyDef("0", 0x0B, 1.0f),
        KeyDef("-", 0x0C, 0.75f), KeyDef("^", 0x0D, 0.75f), KeyDef("￥", 0x7D, 0.75f),
        KeyDef("@", 0x1A, 0.75f), KeyDef("[", 0x1B, 0.75f), KeyDef("]", 0x2B, 0.75f),
        KeyDef("BS", 0x0E, 1.4f),
    )

    /** 2行目（11 キー）: Tab + 英字のみ */
    val rowQ = listOf(
        KeyDef("Tab", 0x0F, 1.5f),
        KeyDef("Q", 0x10, 1.2f), KeyDef("W", 0x11, 1.2f), KeyDef("E", 0x12, 1.2f),
        KeyDef("R", 0x13, 1.2f), KeyDef("T", 0x14, 1.2f), KeyDef("Y", 0x15, 1.2f),
        KeyDef("U", 0x16, 1.2f), KeyDef("I", 0x17, 1.2f), KeyDef("O", 0x18, 1.2f),
        KeyDef("P", 0x19, 1.2f),
    )

    /** 3行目（13 キー）: CAPS + 英字 + 記号（狭） */
    val rowA = listOf(
        KeyDef("CAPS", 0x3A, 1.7f),
        KeyDef("A", 0x1E, 1.2f), KeyDef("S", 0x1F, 1.2f), KeyDef("D", 0x20, 1.2f),
        KeyDef("F", 0x21, 1.2f), KeyDef("G", 0x22, 1.2f), KeyDef("H", 0x23, 1.2f),
        KeyDef("J", 0x24, 1.2f), KeyDef("K", 0x25, 1.2f), KeyDef("L", 0x26, 1.2f),
        KeyDef(";", 0x27, 0.75f), KeyDef(":", 0x28, 0.75f),
    )

    /** 4行目（11 キー）: 左 Shift + 英字 + 記号（狭） */
    val rowZ = listOf(
        KeyDef("Shift", 0x2A, 1.8f, isModifier = true),
        KeyDef("Z", 0x2C, 1.2f), KeyDef("X", 0x2D, 1.2f), KeyDef("C", 0x2E, 1.2f),
        KeyDef("V", 0x2F, 1.2f), KeyDef("B", 0x30, 1.2f), KeyDef("N", 0x31, 1.2f),
        KeyDef("M", 0x32, 1.2f),
        KeyDef(",", 0x33, 0.75f), KeyDef(".", 0x34, 0.75f), KeyDef("/", 0x35, 0.75f),
    )

    /** 5行目（5 キー）: 修飾キー + Space + Ent */
    val rowBottom = listOf(
        KeyDef("Win", 0x5B, 1.1f, isModifier = true),
        KeyDef("Ctrl", 0x1D, 1.1f, isModifier = true),
        KeyDef("Alt", 0x38, 1.1f, isModifier = true),
        KeyDef("Space", 0x39, 2.8f),
        KeyDef("Ent", 0x1C, 1.4f),
    )

    // ---- Fn レイヤー（通常の行構成に合わせたキー数で副ラベルガイド対応）----

    /** 行 1（15 キー）: Esc + F1〜F12 + Ins + BS */
    val fnRowNumber = listOf(
        KeyDef("Esc", 0x01, 1.4f),
        KeyDef("F1", 0x3B, 1.0f), KeyDef("F2", 0x3C, 1.0f), KeyDef("F3", 0x3D, 1.0f),
        KeyDef("F4", 0x3E, 1.0f), KeyDef("F5", 0x3F, 1.0f), KeyDef("F6", 0x40, 1.0f),
        KeyDef("F7", 0x41, 1.0f), KeyDef("F8", 0x42, 1.0f), KeyDef("F9", 0x43, 1.0f),
        KeyDef("F10", 0x44, 1.0f), KeyDef("F11", 0x57, 0.75f), KeyDef("F12", 0x58, 0.75f),
        KeyDef("Ins", 0x52, 0.75f),
        KeyDef("BS", 0x0E, 1.4f),
    )

    /** 行 2（11 キー）: Tab + 編集キー + テンキー */
    val fnRowQ = listOf(
        KeyDef("Tab", 0x0F, 1.5f),
        KeyDef("Home", 0x47, 1.0f), KeyDef("End", 0x4F, 1.0f), KeyDef("PgUp", 0x49, 1.0f), KeyDef("PgDn", 0x51, 1.0f),
        KeyDef("Del", 0x53, 1.0f),
        KeyDef("/", 0x35, 0.8f), KeyDef("*", 0x37, 0.8f),
        KeyDef("7", 0x08, 1.0f), KeyDef("8", 0x09, 1.0f),
    )

    /** 行 3（13 キー）: CAPS + 矢印群 + テンキー + 記号 */
    val fnRowA = listOf(
        KeyDef("CAPS", 0x3A, 1.7f),
        KeyDef("←", 0x4B, 1.0f), KeyDef("↑", 0x48, 1.0f), KeyDef("↓", 0x50, 1.0f), KeyDef("→", 0x4D, 1.0f),
        KeyDef("4", 0x05, 1.0f), KeyDef("5", 0x06, 1.0f), KeyDef("6", 0x07, 1.0f),
        KeyDef("9", 0x0A, 1.0f), KeyDef("0", 0x0B, 1.0f), KeyDef(".", 0x34, 0.8f),
        KeyDef(";", 0x27, 0.75f), KeyDef(":", 0x28, 0.75f),
    )

    /** 行 4（11 キー）: Shift + テンキー/演算残り + Esc/F 群 */
    val fnRowZ = listOf(
        KeyDef("Shift", 0x2A, 1.8f, isModifier = true),
        KeyDef("-", 0x0C, 0.8f), KeyDef("+", 0x0A, 0.8f), KeyDef("*", 0x37, 0.8f), KeyDef("/", 0x35, 0.8f),
        KeyDef("Esc", 0x01, 1.0f), KeyDef("F11", 0x57, 1.0f), KeyDef("F12", 0x58, 1.0f),
        KeyDef("0", 0x0B, 1.0f), KeyDef(".", 0x34, 0.8f),
        KeyDef("7", 0x08, 1.0f),
    )

    /** 行 5（5 キー）: 通常と同じ */
    val fnRowBottom = listOf(
        KeyDef("Win", 0x5B, 1.1f, isModifier = true),
        KeyDef("Ctrl", 0x1D, 1.1f, isModifier = true),
        KeyDef("Alt", 0x38, 1.1f, isModifier = true),
        KeyDef("Space", 0x39, 2.8f),
        KeyDef("Ent", 0x1C, 1.4f),
    )

    fun rows(fnMode: Boolean): List<List<KeyDef>> = if (fnMode) {
        listOf(fnRowNumber, fnRowQ, fnRowA, fnRowZ, fnRowBottom)
    } else {
        listOf(rowNumber, rowQ, rowA, rowZ, rowBottom)
    }
}
