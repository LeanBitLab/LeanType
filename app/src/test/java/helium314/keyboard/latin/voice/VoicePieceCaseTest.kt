// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoicePieceCaseTest {
    // stands in for the dictionary: Of/And/Will are lowercase words, London and Monday are only names
    private val words = setOf("Of", "And", "Will", "The")
    private fun fix(text: String) = lowercaseContinuation(text) { it in words }

    @Test fun normalWordLosesItsCapital() = assertEquals("and then we went", fix("And then we went"))
    @Test fun nameKeepsItsCapital() = assertEquals("London was cold", fix("London was cold"))
    @Test fun iAndItsContractionsStay() {
        assertEquals("I think so", lowercaseContinuation("I think so") { true })
        assertEquals("I'm sure", lowercaseContinuation("I'm sure") { true })
        assertEquals("I\u2019ll go", lowercaseContinuation("I\u2019ll go") { true })
    }
    @Test fun acronymAndMixedCaseStay() {
        assertEquals("NASA said", lowercaseContinuation("NASA said") { true })
        assertEquals("iPhone is", lowercaseContinuation("iPhone is") { true })
        assertEquals("McDonald went", lowercaseContinuation("McDonald went") { true })
    }
    @Test fun alreadyLowercaseAndNonLettersAreLeftAlone() {
        assertEquals("and then", fix("and then"))
        assertEquals("42 people", fix("42 people"))
        assertEquals("", fix(""))
    }
    @Test fun onlyTheFirstLetterChanges() = assertEquals("the End of it. And so", fix("The End of it. And so"))
}
