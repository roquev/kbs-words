package com.kbs.words.engine

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * Graphe acyclique minimal (DAWG) des mots autorisés, avec une classe de fréquence par mot
 * (1 = très courant … 8 = rare, 9 = accepté mais jamais proposé par l'application :
 * mots vulgaires, mots rares venus du Wiktionnaire, mots ajoutés par le joueur).
 *
 * Arête : bits 0-4 lettre, bit 5 fin de mot, bit 6 dernière arête du nœud,
 * bits 7-31 indice de la première arête du nœud fils (0 = aucun).
 */
class Lexicon private constructor(
    val alphabetSize: Int,
    private val edges: IntArray,
    private val tiers: ByteArray,
) {
    /** Nombre de mots accessibles depuis chaque nœud (hachage parfait mot → rang). */
    private val nodeWords = IntArray(edges.size) { -1 }

    val wordCount: Int get() = tiers.size

    /** Mots ajoutés par le joueur, sous la forme donnée par [extraKey]. */
    @Volatile
    var extra: Set<String> = emptySet()

    private fun added(word: IntArray, length: Int): Boolean =
        length >= 2 && extra.isNotEmpty() && extraKey(word, length) in extra

    init {
        if (edges.size > 1) count(ROOT)
    }

    fun letterOf(edge: Int): Int = edges[edge] and 31
    fun isWordEnd(edge: Int): Boolean = edges[edge] and 32 != 0
    fun isLast(edge: Int): Boolean = edges[edge] and 64 != 0
    fun childOf(edge: Int): Int = edges[edge] ushr 7

    /** Arête portant [letter] dans le nœud [node], ou -1. */
    fun edge(node: Int, letter: Int): Int {
        if (node == 0) return -1
        var e = node
        while (true) {
            val v = edges[e]
            val l = v and 31
            if (l == letter) return e
            if (l > letter || v and 64 != 0) return -1
            e++
        }
    }

    private fun count(node: Int): Int {
        if (node == 0) return 0
        if (nodeWords[node] >= 0) return nodeWords[node]
        var total = 0
        var e = node
        while (true) {
            if (isWordEnd(e)) total++
            total += count(childOf(e))
            if (isLast(e)) break
            e++
        }
        nodeWords[node] = total
        return total
    }

    /** Rang alphabétique du mot, ou -1 s'il n'existe pas. */
    fun indexOf(word: IntArray, length: Int = word.size): Int {
        if (length == 0 || edges.size <= 1) return -1
        var node = ROOT
        var index = 0
        for (i in 0 until length) {
            if (node == 0) return -1
            var e = node
            while (true) {
                val l = letterOf(e)
                if (l == word[i]) break
                if (l > word[i] || isLast(e)) return -1
                if (isWordEnd(e)) index++
                index += count(childOf(e))
                e++
            }
            if (i == length - 1) return if (isWordEnd(e)) index else -1
            if (isWordEnd(e)) index++
            node = childOf(e)
        }
        return -1
    }

    fun contains(word: IntArray, length: Int = word.size): Boolean =
        indexOf(word, length) >= 0 || added(word, length)

    /** Classe de fréquence, ou 0 si le mot n'existe pas. */
    fun tier(word: IntArray, length: Int = word.size): Int {
        val i = indexOf(word, length)
        return if (i >= 0) tiers[i].toInt() else if (added(word, length)) NEVER_PROPOSED else 0
    }

    companion object {
        const val ROOT = 1
        const val NEVER_PROPOSED = 9

        /** Une lettre par tuile (les tuiles CH, LL, RR comptent pour une). */
        fun extraKey(word: IntArray, length: Int = word.size): String = String(CharArray(length) { 'A' + word[it] })

        fun load(input: InputStream): Lexicon {
            DataInputStream(input.buffered()).use { s ->
                val magic = ByteArray(4)
                s.readFully(magic)
                require(String(magic) == "KBSL") { "Fichier lexique invalide" }
                require(s.readUnsignedShort() == 1) { "Version de lexique inconnue" }
                val alphabet = s.readUnsignedByte()
                val edgeCount = s.readInt()
                val bytes = ByteArray(edgeCount * 4)
                s.readFully(bytes)
                val edges = IntArray(edgeCount)
                ByteBuffer.wrap(bytes).asIntBuffer().get(edges)
                val tiers = ByteArray(s.readInt())
                s.readFully(tiers)
                return Lexicon(alphabet, edges, tiers)
            }
        }
    }
}
