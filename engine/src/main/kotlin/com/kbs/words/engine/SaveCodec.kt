package com.kbs.words.engine

import java.util.zip.CRC32

/** Sauvegarde texte versionnée, protégée par une somme de contrôle. */
object SaveCodec {
    private const val HEADER = "KBSW1"

    fun clean(text: String): String = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    fun seal(body: String): String = "$body\nC\t${crc(body)}"

    /** Renvoie le contenu si la somme de contrôle est juste, sinon null. */
    fun open(text: String): List<String>? {
        val cut = text.lastIndexOf("\nC\t")
        if (cut < 0) return null
        val body = text.substring(0, cut)
        if (text.substring(cut + 3).trim() != crc(body)) return null
        return body.split("\n")
    }

    private fun crc(body: String): String {
        val c = CRC32()
        c.update(body.toByteArray(Charsets.UTF_8))
        return java.lang.Long.toHexString(c.value)
    }

    private fun ints(list: List<Int>): String = list.joinToString(",")
    private fun parseInts(s: String): MutableList<Int> =
        if (s.isEmpty()) mutableListOf() else s.split(",").map { it.toInt() }.toMutableList()

    private fun placed(list: List<Placement>): String =
        list.joinToString(",") { "${it.cell}:${Tile.of(it.letter, it.blank)}" }

    private fun parsePlaced(s: String): List<Placement> =
        if (s.isEmpty()) {
            emptyList()
        } else {
            s.split(",").map {
                val (cell, tile) = it.split(":").map(String::toInt)
                Placement(cell / SIZE, cell % SIZE, Tile.letter(tile), Tile.isBlank(tile))
            }
        }

    fun encode(game: Game): String {
        val out = StringBuilder(HEADER)
        out.append("\nG\t${game.language.code}\t${game.seed}\t${game.current}\t${game.scoreless}\t${game.endReason.name}\t${game.resigned}")
        for (p in game.players) {
            out.append("\nP\t${p.aiLevel}\t${p.profileId}\t${p.score}\t${ints(p.rack)}\t${clean(p.name)}")
        }
        val cells = (0 until SIZE * SIZE).filter { !game.board.isEmpty(it) }
        out.append("\nB\t" + cells.joinToString(",") { "$it:${game.board.tile(it)}" })
        out.append("\nS\t${ints(game.bag)}")
        for (t in game.history) {
            out.append(
                "\nH\t${t.player}\t${t.type.name}\t${t.score}\t${t.exchanged}\t${ints(t.rackBefore)}" +
                    "\t${placed(t.placements)}\t${t.words.joinToString(",")}",
            )
        }
        return seal(out.toString())
    }

    fun decode(text: String): Game? = try {
        val lines = open(text)
        if (lines == null || lines.firstOrNull() != HEADER) {
            null
        } else {
            val g = lines[1].split("\t")
            val players = ArrayList<PlayerState>()
            val board = Board()
            var bag = mutableListOf<Int>()
            val history = mutableListOf<TurnRecord>()
            for (line in lines.drop(2)) {
                val f = line.split("\t")
                when (f[0]) {
                    "P" -> players.add(PlayerState(f[5], f[1].toInt(), f[2].toLong(), parseInts(f[4]), f[3].toInt()))
                    "B" -> if (f[1].isNotEmpty()) {
                        for (pair in f[1].split(",")) {
                            val (cell, tile) = pair.split(":").map(String::toInt)
                            board.put(cell, tile)
                        }
                    }
                    "S" -> bag = parseInts(f[1])
                    "H" -> history.add(
                        TurnRecord(
                            f[1].toInt(),
                            TurnType.valueOf(f[2]),
                            parseInts(f[5]),
                            parsePlaced(f[6]),
                            if (f[7].isEmpty()) emptyList() else f[7].split(","),
                            f[3].toInt(),
                            f[4].toInt(),
                        ),
                    )
                }
            }
            require(players.isNotEmpty())
            Game(
                Language.of(g[1]), players, board, bag, g[2].toLong(), g[3].toInt(), g[4].toInt(),
                EndReason.valueOf(g[5]), history, g[6].toInt(),
            )
        }
    } catch (e: RuntimeException) {
        null
    }
}
