package com.kbs.words.engine

/** Index de tuile réservé au joker (lettre blanche) dans un chevalet. */
const val BLANK = 31
const val RACK_SIZE = 7

private val LATIN = ('A'..'Z').map { it.toString() }
private val SPANISH = "ABCDEFGHIJKLMNÑOPQRSTUVWXYZ".map { it.toString() } + listOf("CH", "LL", "RR")

/**
 * Langue de jeu : alphabet de tuiles, distribution et valeurs.
 * L'ordre de [symbols] doit rester identique à celui de tools/build_lexicons.py.
 * [spec] : « LETTRE:nombre:valeur » ; une lettre absente du sac n'est jouable qu'au joker.
 */
enum class Language(
    val code: String,
    val displayName: String,
    val symbols: List<String>,
    spec: String,
    val blanks: Int,
) {
    FR(
        "fr", "Français", LATIN,
        "A:9:1 B:2:3 C:2:3 D:3:2 E:15:1 F:2:4 G:2:2 H:2:4 I:8:1 J:1:8 K:1:10 L:5:1 M:3:2 N:6:1 " +
            "O:6:1 P:2:3 Q:1:8 R:6:1 S:6:1 T:6:1 U:6:1 V:2:4 W:1:10 X:1:10 Y:1:10 Z:1:10",
        2,
    ),
    EN(
        "en", "English", LATIN,
        "A:9:1 B:2:3 C:2:3 D:4:2 E:12:1 F:2:4 G:3:2 H:2:4 I:9:1 J:1:8 K:1:5 L:4:1 M:2:3 N:6:1 " +
            "O:8:1 P:2:3 Q:1:10 R:6:1 S:4:1 T:6:1 U:4:1 V:2:4 W:2:4 X:1:8 Y:2:4 Z:1:10",
        2,
    ),
    ES(
        "es", "Español", SPANISH,
        "A:12:1 B:2:3 C:4:3 D:5:2 E:12:1 F:1:4 G:2:2 H:2:4 I:6:1 J:1:8 L:4:1 M:2:3 N:5:1 Ñ:1:8 " +
            "O:9:1 P:2:3 Q:1:5 R:5:1 S:6:1 T:4:1 U:5:1 V:1:4 X:1:8 Y:1:4 Z:1:10 CH:1:5 LL:1:8 RR:1:8",
        2,
    );

    val counts: IntArray = IntArray(symbols.size)
    val values: IntArray = IntArray(symbols.size)

    init {
        for (part in spec.split(" ")) {
            val (symbol, count, value) = part.split(":")
            val i = symbols.indexOf(symbol)
            counts[i] = count.toInt()
            values[i] = value.toInt()
        }
    }

    val size: Int get() = symbols.size
    val tileTotal: Int get() = counts.sum() + blanks

    fun symbol(tile: Int): String = if (tile == BLANK) "?" else symbols[tile]

    fun value(tile: Int): Int = if (tile == BLANK) 0 else values[tile]

    fun isVowel(tile: Int): Boolean = tile != BLANK && symbols[tile] in listOf("A", "E", "I", "O", "U", "Y")

    /** Convertit une clé sans accents (« CHICO ») en tuiles ; null si un caractère est inconnu. */
    fun encode(key: String): IntArray? {
        val out = ArrayList<Int>(key.length)
        var i = 0
        while (i < key.length) {
            if (this == ES && i + 1 < key.length) {
                val two = symbols.indexOf(key.substring(i, i + 2))
                if (two >= 0) {
                    out.add(two)
                    i += 2
                    continue
                }
            }
            val one = symbols.indexOf(key[i].toString())
            if (one < 0) return null
            out.add(one)
            i++
        }
        return out.toIntArray()
    }

    fun decode(tiles: IntArray): String = tiles.joinToString("") { symbol(it) }

    /**
     * Normalise une saisie libre selon les règles d'accents : majuscules, accents retirés,
     * Œ→OE, Æ→AE, Ç→C ; en espagnol le Ñ reste distinct du N.
     */
    fun fold(text: String): String {
        val out = StringBuilder()
        for (raw in text.lowercase()) {
            val c = when (raw) {
                'à', 'â', 'ä', 'á', 'ã' -> "a"
                'é', 'è', 'ê', 'ë' -> "e"
                'î', 'ï', 'í', 'ì' -> "i"
                'ô', 'ö', 'ó', 'ò', 'õ' -> "o"
                'ù', 'û', 'ü', 'ú' -> "u"
                'ÿ' -> "y"
                'ç' -> "c"
                'œ' -> "oe"
                'æ' -> "ae"
                'ñ' -> if (this == ES) "Ñ" else "n"
                else -> raw.toString()
            }
            out.append(c)
        }
        return out.toString().uppercase().filter { it in 'A'..'Z' || (it == 'Ñ' && this == ES) }
    }

    companion object {
        fun of(code: String): Language = entries.firstOrNull { it.code == code } ?: FR
    }
}
