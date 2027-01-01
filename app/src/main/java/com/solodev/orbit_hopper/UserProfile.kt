package com.solodev.orbit_hopper

import kotlin.random.Random

data class ProfileIcon(
    val id: String,
    val title: String,
    val emoji: String,
    val color: Int // ARGB Int color for avatar background
)

data class UserProfile(
    val deviceId: String,
    val name: String,
    val iconId: String,
    val bestScore: Int,
    val totalStars: Int
) {
    val icon: ProfileIcon
        get() = ProfileIconPresets.getIconById(iconId)
}

object ProfileIconPresets {
    val ALL_ICONS = listOf(
        ProfileIcon("rocket", "Rocket", "🚀", 0xFF00E5FF.toInt()),
        ProfileIcon("astronaut", "Astronaut", "👨‍🚀", 0xFFAB47BC.toInt()),
        ProfileIcon("planet", "Saturn", "🪐", 0xFFFFB74D.toInt()),
        ProfileIcon("comet", "Comet", "☄️", 0xFF29B6F6.toInt()),
        ProfileIcon("star", "Starlight", "🌟", 0xFFFFD54F.toInt()),
        ProfileIcon("alien", "Cosmic Alien", "👽", 0xFF66BB6A.toInt()),
        ProfileIcon("ufo", "UFO Explorer", "🛸", 0xFF26A69A.toInt()),
        ProfileIcon("satellite", "Satellite", "🛰️", 0xFF78909C.toInt()),
        ProfileIcon("moon", "Lunar Orbiter", "🌕", 0xFFFFF176.toInt()),
        ProfileIcon("bot", "Galactic Bot", "👾", 0xFFEC407A.toInt()),
        ProfileIcon("galaxy", "Galaxy Hopper", "🌌", 0xFF7E57C2.toInt()),
        ProfileIcon("supernova", "Supernova", "💥", 0xFFFF7043.toInt())
    )

    fun getIconById(id: String): ProfileIcon {
        return ALL_ICONS.firstOrNull { it.id == id } ?: ALL_ICONS.first()
    }

    fun getRandomIcon(): ProfileIcon {
        return ALL_ICONS.random()
    }
}

object RandomProfileGenerator {
    private val ADJECTIVES = listOf(
        "Cosmic", "Galactic", "Starlight", "Astro", "Nebula",
        "Quantum", "Lunar", "Solar", "Orbit", "Void",
        "Celestial", "Interstellar", "Hyper", "Nova"
    )

    private val NOUNS = listOf(
        "Hopper", "Voyager", "Explorer", "Pilot", "Jumper",
        "Orbiter", "Rider", "Runner", "Traveler", "Drifter",
        "Capitan", "Navigator"
    )

    fun generateName(): String {
        val adj = ADJECTIVES.random()
        val noun = NOUNS.random()
        val num = Random.nextInt(100, 9999)
        return "$adj $noun #$num"
    }
}
