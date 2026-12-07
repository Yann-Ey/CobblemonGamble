package io.github.yanney.cobblemongamble.value;

/** Bonus et malus qui peuvent tomber sur la roue, en plus du résultat normal. */
public enum Twist {
    /** Gagné : la cible est donnée en double. */
    JACKPOT("jackpot", true),
    /** Perdu : la mise est rendue. */
    FREE_SPIN("free_spin", true),
    /** Gagné un Pokémon : il devient shiny. */
    SHINY("shiny", true),
    /** Chance en plus pendant quelques minutes. */
    HOT_STREAK("hot_streak", true),
    /** Chance en moins pendant quelques minutes. */
    CURSE("curse", false),
    /** Gagné une pile d'objets : un quart part en taxe. */
    TAX("tax", false),
    /** Gagné, en multijoueur : le gain part chez un autre joueur au hasard. */
    TEAM_ROCKET("team_rocket", false),
    /** Nausée et lenteur pendant 20 secondes. */
    DIZZY("dizzy", false);

    public final String id;
    public final boolean bonus;

    Twist(String id, boolean bonus) {
        this.id = id;
        this.bonus = bonus;
    }

    public static Twist byOrdinal(int i) {
        return i >= 0 && i < values().length ? values()[i] : null;
    }
}
