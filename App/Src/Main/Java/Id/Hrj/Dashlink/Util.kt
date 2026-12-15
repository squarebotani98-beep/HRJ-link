package id.hrj.dashlink

import java.text.Normalizer

/** Layar dashboard hanya bisa huruf ASCII: buang aksen/emoji, ganti '|' dan potong panjangnya. */
fun ascii(s: String?, max: Int): String {
    if (s == null) return ""
    val n = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    val sb = StringBuilder()
    for (ch in n) {
        if (ch == '|') sb.append('/')
        else if (ch.code in 32..126) sb.append(ch)
        else if (ch == '\n' || ch == '\r' || ch == '\t') sb.append(' ')
    }
    val r = sb.toString().trim().replace(Regex("\\s+"), " ")
    return if (r.length > max) r.substring(0, max) else r
}
