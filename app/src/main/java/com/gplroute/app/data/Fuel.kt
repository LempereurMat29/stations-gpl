package com.gplroute.app.data

/** Carburants proposés ; [key] est le préfixe des colonnes du flux officiel (ex. gplc_prix). */
enum class Fuel(val key: String, val label: String) {
    GPL("gplc", "GPL"),
    GAZOLE("gazole", "Gazole"),
    E10("e10", "SP95-E10"),
    SP95("sp95", "SP95"),
    SP98("sp98", "SP98"),
}

/** Toutes les colonnes « _maj », pour savoir si une station transmet encore ses prix. */
val ALL_FUEL_KEYS = listOf("gplc", "gazole", "sp95", "e10", "sp98", "e85")
