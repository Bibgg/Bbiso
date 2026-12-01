package com.example.data.model

/**
 * Fixed sub-community choices. The chosen slug is saved on the server as a post tag.
 */
object SubCommunities {
    val all: List<Community> = listOf(
        "General",
        "Technology",
        "Education",
        "Entertainment",
        "News",
        "Gaming",
        "Sports",
        "Music",
        "Movies",
        "Comedy",
        "Business",
        "Jobs",
        "Health",
        "Food",
        "Travel",
        "Photography",
        "Art",
        "Science"
    ).map { name ->
        val key = name.lowercase()
        Community(id = key, slug = "c/$key", name = name, iconUrl = "", memberCount = "")
    }

    fun fromTags(tags: List<String>): Community? =
        tags.firstNotNullOfOrNull { tag -> all.firstOrNull { it.slug == tag } }
}
