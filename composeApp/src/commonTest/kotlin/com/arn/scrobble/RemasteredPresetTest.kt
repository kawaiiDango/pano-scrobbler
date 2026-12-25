package com.arn.scrobble

import com.arn.scrobble.edits.RegexPresets
import kotlin.test.Test
import kotlin.test.assertEquals

class RemasteredPresetTest {

    private val regex = RegexPresets.REMASTERED_PATTERN.toRegex(RegexOption.IGNORE_CASE)

    private fun check(vararg titles: Pair<String, String>) {
        val expected = titles.map { (title, cleaned) -> "$title -> $cleaned" }
        val actual = titles.map { (title, _) -> "$title -> ${regex.replace(title, "")}" }

        assertEquals(expected.joinToString("\n"), actual.joinToString("\n"))
    }

    @Test
    fun wholeTag() = check(
        "Here Comes The Sun - Remastered 2009" to "Here Comes The Sun",
        "China Grove - 2006 Remaster" to "China Grove",
        "Let It Be (Remastered 2009)" to "Let It Be",
        "How The West Was Won [Remastered]" to "How The West Was Won",
        "Ride the Lightning (Deluxe Remaster)" to "Ride the Lightning",
        "Track (2009 Re-Mastered Digital Version)" to "Track",
        "Wish You Were Here [Remastered] (Remastered Version)" to "Wish You Were Here",
    )

    @Test
    fun yearInItsOwnPart() = check(
        "The Melancholy Spirit - 2016 - Remaster" to "The Melancholy Spirit",
        "Never Gonna Give You Up (2022 - Remaster)" to "Never Gonna Give You Up",
        "Siamese Dream (2011 - Remaster)" to "Siamese Dream",
        "Carmen (1997 - Remaster), Act I: Quels regards!" to "Carmen, Act I: Quels regards!",
        "1979 - Remastered 2012" to "1979",
        "1999 - 2019 Remaster" to "1999",
        "All Revved Up - Live From USA / 1993 / Remastered 2006" to "All Revved Up - Live From USA / 1993",
    )

    @Test
    fun keepsWhatComesBefore() = check(
        "Ticket To Ride - Live / Remastered" to "Ticket To Ride - Live",
        "Master Of Puppets (Deluxe Box Set / Remastered)" to "Master Of Puppets (Deluxe Box Set)",
        "Fallen (Deluxe Edition - Remastered 2023)" to "Fallen (Deluxe Edition)",
        "Alone Again (Re-Recorded / Remastered)" to "Alone Again (Re-Recorded)",
    )

    @Test
    fun keepsWhatComesAfter() = check(
        "Body and Soul - 1999 Remastered - Take 3" to "Body and Soul - Take 3",
        "Trust - Remastered 2004 / Remixed" to "Trust / Remixed",
        "Good Life (Remastered) - Club Mix" to "Good Life - Club Mix",
        "Vasos Vacios - Versión Remasterizada (Live)" to "Vasos Vacios (Live)",
        "Cantaloupe Island - Remastered 1999/Rudy Van Gelder Edition" to "Cantaloupe Island",
        "Demon's Dance (Remastered 2006/Rudy Van Gelder Edition)" to "Demon's Dance",
    )

    @Test
    fun leavesOtherTitlesAlone() = check(
        "Remastered" to "Remastered",
        "Final Fantasy VI Remastered Soundtrack" to "Final Fantasy VI Remastered Soundtrack",
        "Summer - 2016 - Live" to "Summer - 2016 - Live",
        "Paranoid (2009 - Demo)" to "Paranoid (2009 - Demo)",
    )
}
