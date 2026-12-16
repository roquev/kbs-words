package com.kbs.dames.engine

enum class ChallengeType(val label: String, val goal: String) {
    CAPTURE("Meilleure prise", "Plusieurs prises sont permises : trouvez la bonne."),
    COMBINATION("Combinaison", "Sacrifiez pour reprendre davantage."),
    PROMOTION("Aller à dame", "Obtenez une dame."),
    TRAP("Éviter le piège", "Un seul coup ne perd pas de matériel."),
    WIN("Forcer la victoire", "Trouvez le coup qui gagne à coup sûr."),
    DRAW("Sauver la partie", "Un seul coup évite la défaite à l'horizon du calcul."),
    ENDGAME("Résoudre la finale", "Gagnez cette fin de partie."),
}

/**
 * Défi tactique : position et ligne solution. Les coups d'indice pair sont ceux du joueur, les
 * autres les réponses de l'adversaire, jouées automatiquement.
 */
data class Challenge(
    val id: String,
    val type: ChallengeType,
    val variant: Variant,
    val fen: String,
    val line: List<String>,
) {
    val position: Position get() = Position.fromFen(fen, variant)
    val side: Side get() = position.turn
    val playerMoves: Int get() = (line.size + 1) / 2

    /** Retrouve un coup de la solution dans les coups légaux d'une position. */
    fun move(position: Position, ply: Int): Move? =
        MoveGenerator(variant).moves(position, allPaths = true).firstOrNull { it.toString() == line[ply] }

    companion object {
        fun parse(index: Int, text: String): Challenge {
            val f = text.split("|")
            val type = ChallengeType.valueOf(f[0])
            val variant = Variant.valueOf(f[1])
            // Identifiant stable : il dépend du contenu, pas de l'ordre dans la liste.
            val id = "${f[0]}-${f[1].take(3)}-${java.lang.Integer.toHexString((f[2] + f[3]).hashCode())}"
            return Challenge(id, type, variant, f[2], f[3].split(" "))
        }

        val ALL: List<Challenge> by lazy { ChallengeData.LINES.mapIndexed(::parse) }
    }
}
