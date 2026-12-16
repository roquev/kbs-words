package com.kbs.dames.engine

/**
 * Exercice interactif d'une leçon. [line] donne la solution (coups du joueur et réponses
 * alternées) ; [also] liste d'autres premiers coups tout aussi justes. Si [free] est vrai, tout coup
 * légal est accepté et commenté par le calcul.
 */
data class LessonStep(
    val instruction: String,
    val fen: String,
    val success: String = "",
    val line: List<String> = emptyList(),
    val also: List<String> = emptyList(),
    val free: Boolean = false,
    val variant: Variant = Variant.INTERNATIONAL,
) {
    val position: Position get() = Position.fromFen(fen, variant)
}

data class Lesson(val id: String, val chapter: String, val title: String, val text: List<String>, val steps: List<LessonStep>)

object Academy {
    private val START = Position.initial(Variant.INTERNATIONAL).toFen()

    private const val BASICS = "Les bases"
    private const val CAPTURES = "Les prises"
    private const val KINGS = "La promotion et la dame"
    private const val STRATEGY = "La stratégie"
    private const val TACTICS = "Combinaisons et pièges"
    private const val ENDINGS = "Les finales"
    private const val VARIANTS = "Les autres variantes"

    val LESSONS: List<Lesson> by lazy {
        listOf(
            Lesson(
                "damier", BASICS, "Le damier et les pions",
                listOf(
                    "Les dames internationales se jouent sur les 50 cases foncées d'un damier de 10 × 10. Chaque camp a 20 pions.",
                    "Les cases sont numérotées de 1 à 50 ; le noir occupe 1 à 20, l'or 31 à 50. L'or commence.",
                    "Un pion avance d'une case en diagonale, vers le camp adverse.",
                ),
                listOf(LessonStep("Touchez un pion or, puis avancez-le.", START, "C'est un début de partie.", free = true)),
            ),
            Lesson(
                "prise", CAPTURES, "La prise",
                listOf(
                    "Un pion prend en sautant une pièce adverse voisine, si la case juste derrière est libre.",
                    "En dames internationales, le pion prend aussi bien vers l'avant que vers l'arrière.",
                ),
                listOf(
                    LessonStep("Prenez le pion noir.", "W:W28,45:B23,1", "Le pion pris quitte le damier.", listOf("28x19")),
                    LessonStep("Prenez en arrière.", "W:W19,45:B23,1", "La prise en arrière est permise.", listOf("19x28")),
                ),
            ),
            Lesson(
                "obligatoire", CAPTURES, "La prise est obligatoire",
                listOf("Quand une prise est possible, il faut prendre : aucun autre coup n'est permis. Les adversaires s'en servent pour vous attirer."),
                listOf(LessonStep("Un seul coup est légal. Trouvez-le.", "W:W33,40,43:B29,3", "La prise passait avant tout.", listOf("33x24"))),
            ),
            Lesson(
                "rafle", CAPTURES, "La rafle",
                listOf(
                    "Si la pièce qui vient de prendre peut encore prendre, elle continue : c'est la rafle.",
                    "Les pièces prises ne sont retirées qu'à la fin du coup et ne peuvent pas être sautées deux fois.",
                ),
                listOf(LessonStep("Prenez les trois pions en un seul coup.", "W:W32,45:B28,19,9,1", "Trois pièces d'un coup.", listOf("32x23x14x3"))),
            ),
            Lesson(
                "majorite", CAPTURES, "Le plus grand nombre",
                listOf("Entre plusieurs prises, il faut choisir celle qui prend le plus de pièces. Une dame compte comme un pion."),
                listOf(LessonStep("Deux prises semblent possibles : jouez la bonne.", "W:W32:B27,28,19,1", "Deux pièces valent mieux qu'une : la règle l'impose.", listOf("32x23x14"))),
            ),
            Lesson(
                "promotion", KINGS, "La promotion",
                listOf(
                    "Un pion qui termine son coup sur la dernière rangée devient dame.",
                    "S'il ne fait que la traverser pendant une rafle, il reste un pion.",
                ),
                listOf(
                    LessonStep("Allez à dame.", "W:W7,45:B20,21", "Voici votre dame.", listOf("7-1"), also = listOf("7-2")),
                    LessonStep("Faites la rafle : votre pion traverse la dernière rangée.", "W:W13:B9,10,41", "Il est ressorti : il reste un pion.", listOf("13x4x15")),
                ),
            ),
            Lesson(
                "volante", KINGS, "La dame volante",
                listOf(
                    "La dame se déplace d'autant de cases libres qu'elle veut, en diagonale, en avant comme en arrière.",
                    "Elle prend à distance et se pose sur n'importe quelle case libre au-delà de la pièce prise.",
                ),
                listOf(
                    LessonStep("Prenez à distance avec la dame.", "W:WK46:B23,6", "La dame choisit sa case d'arrivée.", listOf("46x19"), also = listOf("46x14", "46x10", "46x5")),
                    LessonStep("Prenez les deux pions : choisissez bien la case d'arrêt.", "W:WK46:B23,9,6", "Seul l'arrêt en 14 permettait la seconde prise.", listOf("46x14x3")),
                ),
            ),
            Lesson(
                "centre", STRATEGY, "Le contrôle du centre",
                listOf(
                    "Les pions du centre ont deux directions et soutiennent les deux ailes. Ceux du bord sont à l'abri mais peu actifs.",
                    "Jouez un coup : le Grand Maître l'évalue.",
                ),
                listOf(LessonStep("Occupez le centre.", START, free = true)),
            ),
            Lesson(
                "developpement", STRATEGY, "Le développement",
                listOf(
                    "Avancez des groupes de pions qui se soutiennent plutôt qu'un pion isolé.",
                    "Gardez quelque temps les pions de votre dernière rangée : ils empêchent l'adversaire d'aller à dame.",
                ),
                listOf(LessonStep("Développez votre jeu.", "W:W28,32,33,37,38,39,41,42,43,44,46,47,48,49,50:B1,2,3,4,5,7,8,9,10,12,13,14,18,19,23", free = true)),
            ),
        ) + ChallengeLessons.build() + listOf(
            Lesson(
                "anglaises", VARIANTS, "Les dames anglaises",
                listOf(
                    "Damier 8 × 8, 12 pions par camp, le noir commence.",
                    "Le pion avance et prend seulement vers l'avant. La dame se déplace d'une seule case. Aucune obligation de prendre le plus grand nombre.",
                    "Un pion qui atteint la dernière rangée pendant une rafle devient dame et s'arrête.",
                ),
                listOf(LessonStep("Prenez : votre pion devient dame.", "W:W9:B6,7,29", "Le coup s'arrête à la promotion.", listOf("9x2"), variant = Variant.ENGLISH)),
            ),
            Lesson(
                "bresiliennes", VARIANTS, "Les dames brésiliennes",
                listOf("Les règles internationales (prise arrière, dame volante, plus grand nombre) sur un damier 8 × 8 avec 12 pions."),
                listOf(LessonStep("Faites la rafle.", "W:W9:B6,7,29", "Le pion traverse la dernière rangée et reste un pion.", listOf("9x2x11"), variant = Variant.BRAZILIAN)),
            ),
        )
    }

    fun lesson(id: String): Lesson? = LESSONS.firstOrNull { it.id == id }

    /** Leçons de tactique et de finale, tirées des défis vérifiés par le calcul. */
    private object ChallengeLessons {
        fun build(): List<Lesson> {
            fun pick(type: ChallengeType) = Challenge.ALL
                .filter { it.type == type && it.variant == Variant.INTERNATIONAL }
                .sortedBy { it.line.size }
            fun steps(type: ChallengeType, count: Int, instruction: String, success: String) =
                pick(type).take(count).map { LessonStep(instruction, it.fen, success, it.line) }
            return listOf(
                Lesson(
                    "combinaisons", TACTICS, "Les combinaisons et le sacrifice",
                    listOf(
                        "Donner un pion pour en reprendre davantage : voilà la combinaison. La prise obligatoire force la réponse adverse.",
                    ),
                    steps(ChallengeType.COMBINATION, 2, "Sacrifiez pour reprendre davantage.", "La combinaison a rapporté."),
                ),
                Lesson(
                    "pieges", TACTICS, "Les pièges",
                    listOf("Avant de jouer, cherchez la prise que votre coup offre à l'adversaire, puis ce qu'elle entraîne."),
                    steps(ChallengeType.TRAP, 2, "Un seul coup évite de perdre du matériel.", "Vous avez évité le piège."),
                ),
                Lesson(
                    "gain", ENDINGS, "Les techniques de gain",
                    listOf("En finale, on gagne en enfermant la dernière pièce adverse ou en la forçant à se donner. Contrôlez la grande diagonale."),
                    steps(ChallengeType.ENDGAME, 2, "Gagnez cette finale.", "Finale gagnée."),
                ),
                Lesson(
                    "nulle", ENDINGS, "Les techniques de nulle",
                    listOf(
                        "Une dame seule peut souvent tenir : gardez la grande diagonale et restez hors de portée.",
                        "Certaines finales sont déclarées nulles après un nombre de coups fixé par le règlement.",
                    ),
                    steps(ChallengeType.DRAW, 2, "Trouvez le seul coup qui ne perd pas.", "La partie peut encore être sauvée."),
                ),
            )
        }
    }
}
