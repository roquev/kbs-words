package com.kbs.words.engine

/**
 * La salle de l'hôte pour une partie de 2 à 4 téléphones : qui est arrivé, sous quel nom, quelle place il occupe,
 * qui est absent ou parti. Aucune connexion ici, seulement la comptabilité : l'application y branche les prises
 * Bluetooth, et les essais la jouent sans Bluetooth.
 */
class LinkRoom(val hostName: String) {
    enum class Presence {
        /** Connecté. */
        HERE,

        /** Coupé : peut revenir avec son nom, la partie l'attend quand vient son tour. */
        AWAY,

        /** Parti pour de bon (ou que l'hôte n'attend plus) : son tour est passé automatiquement. */
        GONE,
    }

    /** Un invité. [name] est le nom donné par l'hôte (rendu unique), [asked] celui que le téléphone avait annoncé. */
    class Member(val name: String, val asked: String, val features: Int) {
        var presence = Presence.HERE
            internal set

        /** Place dans la partie : -1 tant que la partie n'est pas ouverte. */
        var seat = -1
            internal set

        /** Sait jouer à plus de deux (versions 1.8 et suivantes). */
        val multi: Boolean get() = features >= LinkCodec.FEATURES
    }

    private val list = mutableListOf<Member>()

    var started = false
        private set

    /** Les invités dans l'ordre d'arrivée (donc de place). */
    val members: List<Member> get() = list.toList()

    val here: List<Member> get() = list.filter { it.presence == Presence.HERE }
    val away: List<Member> get() = list.filter { it.presence == Presence.AWAY }

    /** Nombre de joueurs de la partie, l'hôte compris, avec ceux qui sont partis (leur place reste dans la partie). */
    val players: Int get() = 1 + list.size

    fun full(): Boolean = list.size >= LinkSeat.MAX_GUESTS

    /** Un nom que personne d'autre ne porte : deux noms identiques rendraient la partie illisible. */
    fun uniqueName(wanted: String): String {
        val base = SaveCodec.clean(wanted).trim().ifEmpty { "Joueur" }.take(MAX_NAME)
        val taken = (list.map { it.name } + hostName).map { it.lowercase() }.toSet()
        if (base.lowercase() !in taken) return base
        var n = 2
        while ("$base ($n)".lowercase() in taken) n++
        return "$base ($n)"
    }

    /** Accueille un invité avant le début de la partie ; null si la salle est pleine ou la partie déjà ouverte. */
    fun admit(wanted: String, features: Int): Member? {
        if (started || full()) return null
        val member = Member(uniqueName(wanted), SaveCodec.clean(wanted).trim(), features)
        list.add(member)
        return member
    }

    /** Un invité s'en va avant le début : sa place est libre, les suivants avancent. */
    fun leave(member: Member) {
        if (!started) list.remove(member)
    }

    /** Les noms de tous ceux qui sont là, l'hôte en premier : ce que montre la salle d'attente. */
    fun names(): List<String> = listOf(hostName) + here.map { it.name }

    /**
     * Ce qui empêche de commencer, ou null si on peut. Les versions 1.6 et 1.7 ne savent jouer qu'à deux :
     * un tel invité ne peut donc jouer qu'en tête à tête avec l'hôte.
     */
    fun problem(): String? {
        val present = here
        if (present.isEmpty()) return "Il faut au moins un autre joueur."
        if (present.size > 1) {
            val old = present.firstOrNull { !it.multi }
            if (old != null) {
                return "${old.name} a une ancienne version du jeu : il ne peut jouer qu'à deux. Retirez-le ou mettez son jeu à jour."
            }
        }
        return null
    }

    /** Ouvre la partie : chacun prend sa place. Renvoie les invités dans l'ordre des places 1, 2, 3. */
    fun start(): List<Member> {
        check(problem() == null) { problem().orEmpty() }
        list.retainAll { it.presence == Presence.HERE }
        list.forEachIndexed { i, m -> m.seat = LinkSeat.GUEST + i }
        started = true
        return members
    }

    /**
     * Revanche : seuls ceux qui sont connectés rejouent, et reprennent des places à partir de 1. Ceux qui étaient
     * absents ou partis ne sont plus dans la partie. Renvoie null s'il n'en reste aucun.
     */
    fun restart(): List<Member>? {
        if (!started) return null
        list.retainAll { it.presence == Presence.HERE }
        if (list.isEmpty()) return null
        list.forEachIndexed { i, m -> m.seat = LinkSeat.GUEST + i }
        return members
    }

    /** Fin de la session : la salle peut accueillir de nouveau. */
    fun reopen() {
        started = false
        list.clear()
    }

    fun disconnected(member: Member) {
        if (started && member.presence == Presence.HERE) member.presence = Presence.AWAY
    }

    fun gone(member: Member) {
        if (started) member.presence = Presence.GONE
    }

    /**
     * Quelqu'un se reconnecte pendant la partie : c'est un absent qui porte ce nom (celui que l'hôte lui a donné,
     * sinon celui qu'il avait annoncé). Les partis pour de bon ne reviennent pas.
     */
    fun returning(name: String): Member? {
        val clean = SaveCodec.clean(name).trim()
        val candidates = away
        return candidates.firstOrNull { it.name == clean } ?: candidates.firstOrNull { it.asked == clean }
    }

    /**
     * Quelqu'un se présente pendant la partie : un absent qui porte ce nom, ou un invité encore compté présent dont
     * la prise est morte sans que l'hôte l'ait remarqué (téléphone éloigné puis rapproché).
     */
    fun claim(name: String): Member? {
        val clean = SaveCodec.clean(name).trim()
        return returning(clean) ?: list.firstOrNull { it.presence == Presence.HERE && it.name == clean }
    }

    fun back(member: Member) {
        if (started && member.presence == Presence.AWAY) member.presence = Presence.HERE
    }

    fun byseat(seat: Int): Member? = list.firstOrNull { it.seat == seat }

    /** Vrai si le joueur à cette place ne joue plus : l'hôte passe son tour à sa place. */
    fun skips(seat: Int): Boolean = byseat(seat)?.presence == Presence.GONE

    /** Tous les invités sont partis pour de bon. */
    fun deserted(): Boolean = started && list.isNotEmpty() && list.all { it.presence == Presence.GONE }

    private companion object {
        const val MAX_NAME = 20
    }
}
