package com.rahmanilab.yamora.data.local.projection

/** A card's identity with the fields its duplicate key is made of (B2.6: `CardKey`). */
data class CardKeyRow(val id: Long, val word: String, val partOfSpeech: String)
