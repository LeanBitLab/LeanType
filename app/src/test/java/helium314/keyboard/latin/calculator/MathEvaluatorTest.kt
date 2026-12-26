// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.calculator

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MathEvaluatorTest {
    private fun result(expression: String) = assertIs<MathResult.Success>(MathEvaluator.evaluate(expression), expression).rawString

    @Test fun minusBeforeANumber() {
        assertEquals("-15", result("5*-3"))
        assertEquals("-5", result("10/-2"))
        assertEquals("0.125", result("2^-3"))
        assertEquals("12", result("10--2"))
        assertEquals("-4", result("-2^2"))
        assertEquals("-1", result("-3+2"))
        assertEquals("-15", result("10/-2*3"))
        assertEquals("-10", result("-(2+3)*2"))
    }

    @Test fun percent() {
        assertEquals("55", result("50+10%"))
        assertEquals("45", result("50-10%"))
        assertEquals("0.5", result("50%"))
        assertEquals("-55", result("-50+10%"))
    }

    @Test fun numberWithTwoDotsIsAnError() {
        assertIs<MathResult.Error>(MathEvaluator.evaluate("1.2.3+4"))
    }

    @Test fun onlyTheSumIsReplaced() {
        assertEquals("2+2=", MathEvaluator.evaluateInline("x=2+2=")?.fullMatchedText)
        assertEquals("2+2=", MathEvaluator.evaluateInline("(2+2=")?.fullMatchedText)
        assertEquals("2+2 =", MathEvaluator.evaluateInline("total 2+2 =")?.fullMatchedText)
        assertEquals("(2+2)*3=", MathEvaluator.evaluateInline("(2+2)*3=")?.fullMatchedText)
    }
}
