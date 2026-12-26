package io.github.kimzam30.nhakobeam.stage

import io.github.kimzam30.nhakobeam.state.RoomPerson

data class RoomItemAnchor(
    val id: String,
    val label: String,
    val l: Float,
    val t: Float,
    val w: Float,
    val h: Float,
    val tagTop: Boolean = false,
)

data class RoomThemeDef(
    val person: RoomPerson,
    val landAsset: String,
    val portAsset: String,
    val itemsLand: List<RoomItemAnchor>,
    val itemsPort: List<RoomItemAnchor>,
)

object RoomThemes {
    val all: List<RoomThemeDef> = listOf(
        RoomThemeDef(
            person = RoomPerson.Gamer,
            landAsset = "room-themes/gamer-land.webp",
            portAsset = "room-themes/gamer-port.webp",
            itemsLand = listOf(
                RoomItemAnchor("pc", "Dual PC", 75f, 41f, 14f, 16f, tagTop = true),
                RoomItemAnchor("lava", "Lava Lamp", 24f, 38f, 4f, 15f, tagTop = true),
                RoomItemAnchor("teddy", "Teddy Bear", 21f, 51f, 6f, 11f),
                RoomItemAnchor("arcade", "Mini Arcade", 87f, 42f, 12f, 42f, tagTop = true),
                RoomItemAnchor("speaker", "Speaker", 64f, 50f, 3f, 7f, tagTop = true),
                RoomItemAnchor("tank", "Aquarium", 1f, 74f, 20f, 22f, tagTop = true),
                RoomItemAnchor("handheld", "Handheld", 45f, 87f, 8f, 11f, tagTop = true),
            ),
            itemsPort = listOf(
                RoomItemAnchor("pc", "Dual PC", 64f, 49f, 21f, 10f, tagTop = true),
                RoomItemAnchor("lava", "Lava Lamp", 22f, 38f, 6f, 10f, tagTop = true),
                RoomItemAnchor("teddy", "Teddy Bear", 27f, 53f, 9f, 7f),
                RoomItemAnchor("arcade", "Mini Arcade", 83f, 50f, 16f, 27f, tagTop = true),
                RoomItemAnchor("tank", "Aquarium", 2f, 80f, 40f, 16f, tagTop = true),
                RoomItemAnchor("handheld", "Handheld", 46f, 90f, 15f, 8f, tagTop = true),
            ),
        ),
        RoomThemeDef(
            person = RoomPerson.Boy,
            landAsset = "room-themes/boy-land.webp",
            portAsset = "room-themes/boy-port.webp",
            itemsLand = listOf(
                RoomItemAnchor("pc", "Monitor", 69f, 37f, 17f, 18f, tagTop = true),
                RoomItemAnchor("lava", "Lava Lamp", 7f, 41f, 4f, 18f, tagTop = true),
                RoomItemAnchor("tab", "Drawing Tab", 68f, 55f, 10f, 9f),
                RoomItemAnchor("speaker", "Speaker", 94f, 55f, 5f, 11f, tagTop = true),
                RoomItemAnchor("phone", "Phone", 81f, 69f, 6f, 5f, tagTop = true),
                RoomItemAnchor("cat", "Sleeping Cat", 22f, 84f, 14f, 13f, tagTop = true),
            ),
            itemsPort = listOf(
                RoomItemAnchor("pc", "Monitor", 18f, 47f, 34f, 10f, tagTop = true),
                RoomItemAnchor("phones", "Headphones", 14f, 30f, 8f, 7f, tagTop = true),
                RoomItemAnchor("tab", "Drawing Tab", 11f, 57f, 14f, 6f),
                RoomItemAnchor("cat", "Sleeping Cat", 60f, 80f, 25f, 8f, tagTop = true),
                RoomItemAnchor("handheld", "Handheld", 17f, 89f, 12f, 8f, tagTop = true),
            ),
        ),
        RoomThemeDef(
            person = RoomPerson.Girl,
            landAsset = "room-themes/girl-land.webp",
            portAsset = "room-themes/girl-port.webp",
            itemsLand = listOf(
                RoomItemAnchor("laptop", "Laptop", 81f, 48f, 11f, 13f, tagTop = true),
                RoomItemAnchor("teddy", "Teddy Bear", 33f, 50f, 6f, 11f, tagTop = true),
                RoomItemAnchor("tab", "Drawing Tab", 67f, 51f, 10f, 11f, tagTop = true),
                RoomItemAnchor("matcha", "Matcha", 47f, 78f, 5f, 9f, tagTop = true),
                RoomItemAnchor("cat", "Calico Cat", 35f, 83f, 12f, 12f, tagTop = true),
                RoomItemAnchor("handheld", "Handheld", 73f, 88f, 9f, 8f, tagTop = true),
            ),
            itemsPort = listOf(
                RoomItemAnchor("laptop", "Laptop", 60f, 49f, 18f, 8f, tagTop = true),
                RoomItemAnchor("teddy", "Plushies", 2f, 26f, 15f, 7f),
                RoomItemAnchor("tab", "Drawing Tab", 43f, 55f, 16f, 5f, tagTop = true),
                RoomItemAnchor("cat", "Calico Cat", 59f, 78f, 25f, 9f, tagTop = true),
                RoomItemAnchor("handheld", "Handheld", 73f, 86f, 20f, 7f, tagTop = true),
            ),
        ),
        RoomThemeDef(
            person = RoomPerson.Sunset,
            landAsset = "room-themes/sunset-land.webp",
            portAsset = "room-themes/sunset-port.webp",
            itemsLand = listOf(
                RoomItemAnchor("crt", "Retro CRT", 58f, 46f, 13f, 19f, tagTop = true),
                RoomItemAnchor("laptop", "Laptop", 19f, 50f, 14f, 13f, tagTop = true),
                RoomItemAnchor("pad", "Gamepad", 80f, 62f, 8f, 6f, tagTop = true),
                RoomItemAnchor("lantern", "Brass Lantern", 4f, 60f, 8f, 22f, tagTop = true),
            ),
            itemsPort = listOf(
                RoomItemAnchor("crt", "Retro CRT", 58f, 42f, 16f, 10f, tagTop = true),
                RoomItemAnchor("laptop", "Laptop", 16f, 44f, 16f, 7f, tagTop = true),
                RoomItemAnchor("lantern", "Brass Lantern", 1f, 55f, 12f, 10f),
                RoomItemAnchor("handheld", "Handheld", 5f, 80f, 22f, 9f, tagTop = true),
            ),
        ),
        RoomThemeDef(
            person = RoomPerson.Midnight,
            landAsset = "room-themes/midnight-land.webp",
            portAsset = "room-themes/midnight-port.webp",
            itemsLand = listOf(
                RoomItemAnchor("pc", "Monitor", 64f, 43f, 16f, 21f, tagTop = true),
                RoomItemAnchor("orb", "Amber Orb", 53f, 52f, 7f, 11f, tagTop = true),
                RoomItemAnchor("phones", "Headphones", 38f, 36f, 7f, 17f, tagTop = true),
                RoomItemAnchor("tab", "Desk Tablet", 79f, 69f, 10f, 6f, tagTop = true),
                RoomItemAnchor("speaker", "Speaker", 48f, 54f, 5f, 8f, tagTop = true),
            ),
            itemsPort = listOf(
                RoomItemAnchor("pc", "Cyan CRT", 57f, 39f, 25f, 13f, tagTop = true),
                RoomItemAnchor("phones", "Headphones", 45f, 42f, 10f, 8f, tagTop = true),
                RoomItemAnchor("orb", "Amber Orb", 84f, 46f, 13f, 8f, tagTop = true),
                RoomItemAnchor("tab", "Drawing Tab", 33f, 49f, 17f, 5f),
                RoomItemAnchor("phone", "Phone", 81f, 56f, 11f, 4f),
            ),
        ),
        RoomThemeDef(
            person = RoomPerson.DevDesk,
            landAsset = "room-themes/devdesk-land.webp",
            portAsset = "room-themes/devdesk-port.webp",
            itemsLand = listOf(
                RoomItemAnchor("pc", "Ultrawide", 39f, 51f, 24f, 19f, tagTop = true),
                RoomItemAnchor("code", "Code Monitor", 22f, 42f, 13f, 26f, tagTop = true),
                RoomItemAnchor("tab", "Side Tablet", 66f, 62f, 13f, 12f, tagTop = true),
                RoomItemAnchor("bulb", "Edison Bulb", 88f, 19f, 6f, 11f),
                RoomItemAnchor("crt", "Mini TV", 7f, 56f, 11f, 14f, tagTop = true),
            ),
            itemsPort = listOf(
                RoomItemAnchor("pc", "Ultrawide", 34f, 50f, 34f, 11f, tagTop = true),
                RoomItemAnchor("code", "Code Monitor", 16f, 47f, 15f, 16f),
                RoomItemAnchor("tab", "Side Tablet", 72f, 59f, 16f, 6f),
                RoomItemAnchor("bulb", "Edison Bulb", 67f, 25f, 8f, 7f, tagTop = true),
            ),
        ),
    )

    fun of(person: RoomPerson): RoomThemeDef = all.find { it.person == person } ?: all.first()
}
