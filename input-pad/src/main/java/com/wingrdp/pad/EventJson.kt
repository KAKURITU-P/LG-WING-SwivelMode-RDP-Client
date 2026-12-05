package com.wingrdp.pad

/**
 * メインアプリ (WingRDP) へ送る入力イベントの JSON シリアライザ。
 * プロトコル: 1 イベント 1 行の JSON。
 */
object EventJson {

    fun hello(displayTouchEnabled: Boolean): String =
        """{"t":"hello","app":"wingpad","v":1,"displayTouch":$displayTouchEnabled}"""

    /** [printed] はキーに印字された文字（あれば cp として添える）。Android 操作側はこちらを使う */
    fun key(sc: Int, down: Boolean, mods: Mods, ext: Boolean, printed: Char? = null): String {
        val c = if (mods.ctrl) 1 else 0
        val s = if (mods.shift) 1 else 0
        val a = if (mods.alt) 1 else 0
        val w = if (mods.win) 1 else 0
        val e = if (ext) 1 else 0
        val cp = printed?.let { ""","cp":${it.code}""" } ?: ""
        return """{"t":"key","sc":$sc,"down":$down,"c":$c,"s":$s,"a":$a,"w":$w,"e":${e}${cp}}"""
    }

    fun unicode(codePoint: Int): String = """{"t":"unicode","cp":$codePoint}"""

    fun mouse(dx: Int, dy: Int): String =
        """{"t":"mouse","dx":$dx,"dy":$dy}"""

    fun tap(btn: String): String =
        """{"t":"tap","btn":"$btn"}"""

    fun button(btn: String, down: Boolean): String =
        """{"t":"btn","btn":"$btn","down":$down}"""

    /** 修飾キーの単発発砲（down+up を送る） */
    fun tapMod(sc: Int, ext: Boolean): String =
        """{"t":"tapmod","sc":$sc,"e":${if (ext) 1 else 0}}"""

    /** セッション切断要求 */
    fun disconnect(): String = """{"t":"disconnect"}"""

    fun displayTouch(enabled: Boolean): String =
        """{"t":"display_touch","enabled":$enabled}"""

    fun scroll(dx: Int, dy: Int): String =
        """{"t":"scroll","dx":$dx,"dy":$dy}"""
}
