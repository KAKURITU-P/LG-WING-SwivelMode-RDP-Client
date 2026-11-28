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

    // ---- 通常レイヤー（初期の均等配置に戻す）----

    /** 1行目（15 キー）: 半角/全角, 数字段, 記号, BS */
    val rowNumber = listOf(
        KeyDef("半/全", 0x29, 1.5f),
        KeyDef("1", 0x02), KeyDef("2", 0x03), KeyDef("3", 0x04),
        KeyDef("4", 0x05), KeyDef("5", 0x06), KeyDef("6", 0x07),
        KeyDef("7", 0x08), KeyDef("8", 0x09), KeyDef("9", 0x0A),
        KeyDef("0", 0x0B),
        KeyDef("-", 0x0C), KeyDef("^", 0x0D), KeyDef("￥", 0x7D),
        KeyDef("BS", 0x0E, 1.5f),
    )

    /** 2行目（14 キー）: Tab, QWERTY 上段, 記号 */
    val rowQ = listOf(
        KeyDef("Tab", 0x0F, 1.5f),
        KeyDef("Q", 0x10), KeyDef("W", 0x11), KeyDef("E", 0x12),
        KeyDef("R", 0x13), KeyDef("T", 0x14), KeyDef("Y", 0x15),
        KeyDef("U", 0x16), KeyDef("I", 0x17), KeyDef("O", 0x18),
        KeyDef("P", 0x19),
        KeyDef("@", 0x1A), KeyDef("[", 0x1B), KeyDef("]", 0x2B),
    )

    /** 3行目（13 キー）: CAPS + ホームポジション + 記号 */
    val rowA = listOf(
        KeyDef("CAPS", 0x3A, 1.8f),
        KeyDef("A", 0x1E), KeyDef("S", 0x1F), KeyDef("D", 0x20),
        KeyDef("F", 0x21), KeyDef("G", 0x22), KeyDef("H", 0x23),
        KeyDef("J", 0x24), KeyDef("K", 0x25), KeyDef("L", 0x26),
        KeyDef(";", 0x27), KeyDef(":", 0x28),
        KeyDef("]", 0x2B),
    )

    /** 4行目（11 キー）: Shift + 下段英字 + 記号 */
    val rowZ = listOf(
        KeyDef("Shift", 0x2A, 2.0f, isModifier = true),
        KeyDef("Z", 0x2C), KeyDef("X", 0x2D), KeyDef("C", 0x2E),
        KeyDef("V", 0x2F), KeyDef("B", 0x30), KeyDef("N", 0x31),
        KeyDef("M", 0x32),
        KeyDef(",", 0x33), KeyDef(".", 0x34), KeyDef("/", 0x35),
    )

    /** 5行目（5 キー）: 修飾キー + Space + Ent */
    val rowBottom = listOf(
        KeyDef("Win", 0x5B, 1.2f, isModifier = true),
        KeyDef("Ctrl", 0x1D, 1.2f, isModifier = true),
        KeyDef("Alt", 0x38, 1.2f, isModifier = true),
        KeyDef("Space", 0x39, 3.0f),
        KeyDef("Ent", 0x1C, 1.5f),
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
