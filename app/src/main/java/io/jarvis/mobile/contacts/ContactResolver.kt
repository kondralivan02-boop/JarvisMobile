package io.jarvis.mobile.contacts

import android.content.Context
import android.provider.ContactsContract

class ContactResolver(private val context: Context) {

    data class ResolvedContact(
        val displayName: String,
        val number: String
    )

    fun resolveUniquePhone(name: String): ResolvedContact {
        val queryName = name.trim()
        require(queryName.isNotBlank()) { "Contact name is empty" }

        data class Match(
            val displayName: String,
            val number: String,
            val primary: Boolean
        )

        val matches = mutableListOf<Match>()
        val phone = ContactsContract.CommonDataKinds.Phone

        context.contentResolver.query(
            phone.CONTENT_URI,
            arrayOf(
                phone.DISPLAY_NAME,
                phone.NUMBER,
                phone.IS_PRIMARY
            ),
            phone.DISPLAY_NAME + " LIKE ?",
            arrayOf("%$queryName%"),
            phone.IS_PRIMARY + " DESC"
        )?.use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow(phone.DISPLAY_NAME)
            val numberIndex = cursor.getColumnIndexOrThrow(phone.NUMBER)
            val primaryIndex = cursor.getColumnIndexOrThrow(phone.IS_PRIMARY)

            while (cursor.moveToNext()) {
                val displayName = cursor.getString(nameIndex).orEmpty().trim()
                val number = cursor.getString(numberIndex).orEmpty().trim()

                if (displayName.isNotBlank() && number.isNotBlank()) {
                    matches += Match(
                        displayName = displayName,
                        number = number,
                        primary = cursor.getInt(primaryIndex) == 1
                    )
                }
            }
        }

        require(matches.isNotEmpty()) {
            "Contact not found: $queryName"
        }

        val exact = matches.filter {
            it.displayName.equals(queryName, ignoreCase = true)
        }
        val candidates = if (exact.isNotEmpty()) exact else matches

        val uniqueNames = candidates
            .map { it.displayName }
            .distinctBy { it.lowercase() }

        require(uniqueNames.size == 1) {
            "Contact name is ambiguous: " +
                uniqueNames.take(5).joinToString()
        }

        val chosen = candidates
            .sortedByDescending { it.primary }
            .first()

        return ResolvedContact(
            displayName = chosen.displayName,
            number = chosen.number
        )
    }
}
