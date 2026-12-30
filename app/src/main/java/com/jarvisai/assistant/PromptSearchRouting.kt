package com.jarvisai.assistant

import java.util.Locale

/** Routes current-information questions to web search without searching ordinary greetings or coding tasks. */
internal fun shouldSearchWeb(prompt: String): Boolean {
    val p = prompt.lowercase(Locale.ROOT).trim()
    if (p.length < 9) return false
    val exclusions = listOf(
        "hello", "hi jarvis", "good morning", "good night", "thank you",
        "write code", "debug this", "fix this code", "translate this",
        "solve this equation", "answer these questions", "match the following",
        "summarize this passage", "explain this code", "make an image", "generate an image",
        "image banao", "photo banao", "tasveer banao"
    )
    if (exclusions.any { p.startsWith(it) || p.contains(it) }) return false
    val webSignals = listOf(
        "search", "google", "internet", "latest", "today", "current", "now",
        "price", "cost", "ticket", "show time", "showtime", "booking", "available",
        "open now", "opening hours", "news", "weather", "train", "flight",
        "cinema", "cinepolis", "mall", "restaurant", "hotel", "near me", "nearby",
        "rate kya", "kitna hai", "kitne ka", "kahan milega", "location",
        "कीमत", "दाम", "टिकट", "आज", "अभी", "लेटेस्ट", "मौसम", "समय", "कहाँ है",
        "कितने का", "कितनी है", "कितना है", "बुकिंग", "मॉल", "सिनेमा", "रेस्टोरेंट"
    )
    return webSignals.any { p.contains(it) } ||
        Regex("(?i)\\b(what is|who is|where is|how much|when does|which one)\\b").containsMatchIn(p)
}

/** Extracts a focused query only when the user explicitly asks for pictures. */
internal fun extractImageQuery(prompt: String): String? {
    val hasImageIntent = Regex("(?i)(image|images|photo|photos|picture|pictures|pic|tasveer|tasveerein|तस्वीर|तस्वीरें|फोटो|चित्र)")
        .containsMatchIn(prompt)
    if (!hasImageIntent) return null
    val ignored = setOf(
        "show", "me", "give", "send", "find", "search", "display", "image", "images",
        "photo", "photos", "picture", "pictures", "pic", "of", "the", "a", "an",
        "please", "dikhao", "dikha", "dikha dena", "do", "bhejo", "bhej", "bhejdo", "dena", "de", "batao", "mujhe", "ki", "ka",
        "ke", "k", "hai", "tasveer", "tasveerein", "फोटो", "तस्वीर", "तस्वीरें", "चित्र",
        "दिखाओ", "दिखा", "दो", "भेजो", "मुझे", "की", "का", "के"
    )
    val query = prompt.trim()
        .replace(Regex("[?!.،,]"), " ")
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() && it.lowercase(Locale.ROOT) !in ignored }
        .joinToString(" ")
        .take(120)
    return query.takeIf { it.isNotBlank() }
}

/** Finds visual topics (vehicles, people, products, animals and places) even without the word "image". */
internal fun autoImageQuery(prompt: String): String? {
    val normalized = prompt.lowercase(Locale.ROOT)
    val nonVisual = listOf(
        "how to", "how do i", "how can i", "why does", "why is", "explain the process",
        "kaise karu", "kaise kare", "kaise karen", "kyun", "क्यों", "कैसे करें", "कैसे करूं",
        "calculate", "solve", "translate", "write code", "debug", "meaning of", "definition of",
        "hello", "hi jarvis", "good morning", "good night", "thank you"
    )
    if (nonVisual.any { normalized.contains(it) }) return null
    val visualTopics = listOf(
        "bike", "motorcycle", "scooter", "car", "vehicle", "truck", "bus", "aircraft", "plane",
        "phone", "mobile", "laptop", "computer", "camera", "watch", "shoes", "dress",
        "person", "people", "actor", "actress", "singer", "celebrity", "president", "scientist",
        "animal", "bird", "dog", "cat", "snake", "flower", "tree", "plant", "fruit",
        "building", "monument", "temple", "place", "city", "country", "mountain", "river",
        "logo", "flag", "weapon", "virus", "bacteria", "planet", "spacecraft", "game character",
        "aprilia", "rs 457", "gp replica", "ducati", "yamaha", "kawasaki", "suzuki", "ktm",
        "royal enfield", "bmw", "mercedes", "tesla", "iphone", "samsung", "pixel", "rs457",
        "बाइक", "मोटरसाइकिल", "स्कूटर", "कार", "गाड़ी", "जानवर", "फूल", "पेड़", "मंदिर", "पहाड़", "नदी"
    )
    val hasNamedEntity = Regex("\\b[A-Z][a-z]{2,}(?:\\s+[A-Z][A-Za-z0-9-]{1,}){1,3}\\b").containsMatchIn(prompt)
    if (visualTopics.none { normalized.contains(it) } && !hasNamedEntity) return null
    return prompt.trim()
        .replace(Regex("(?i)^(what is|who is|tell me about|show me|explain|kya hai|kaun hai|batao|बताओ|क्या है|कौन है)\\s+"), "")
        .replace(Regex("[?!.،,]"), " ")
        .trim()
        .take(120)
        .takeIf { it.isNotBlank() }
}
