package com.wingrdp.main;

/** Display アプリ → Shizuku UserService（shell 権限）間の HID 入力受け渡し。 */
interface IHidInput {
    /** デバイス生成済みなら 1、失敗なら 0 以下を返す */
    int status() = 1;
    /** usage は HID Usage ID。down の際は mods の修飾ビットを押しつぱなしにする */
    oneway void key(int usage, boolean down, int mods) = 2;
    oneway void mouse(int dx, int dy, int buttons, int wheel, int pan) = 3;
    /** 全キーとボタンを離す（モード OFF 時） */
    oneway void releaseAll() = 4;
    /** Shizuku から呼ばれる終了処理 */
    void destroy() = 16777114;
}
