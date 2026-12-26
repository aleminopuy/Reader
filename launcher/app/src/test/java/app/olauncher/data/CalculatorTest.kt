package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorTest {
    @Test
    fun `does sums`() {
        mapOf(
            "2+2" to "4", "12*4.5" to "54", "2 + 3 × 4" to "14", "(2+3)x4=" to "20", "10-2-3" to "5", "100/8/2" to "6.25",
            "0.1+0.2" to "0.3", "1,200*3" to "3600", "-5+2" to "-3", "2*-3" to "-6", "2^3^2" to "512", "-2^2" to "-4",
            "2^-1" to "0.5", "10÷4" to "2.5", "5-5" to "0",
        ).forEach { (sum, answer) -> assertEquals(sum, answer, calculate(sum)) }
    }

    @Test
    fun `percentages work as on a calculator`() {
        mapOf("15% of 80" to "12", "200+10%" to "220", "200-10%" to "180", "50%" to "0.5", "200*10%" to "20", "100+5*10%" to "100.5", "100+(10%)" to "100.1")
            .forEach { (sum, answer) -> assertEquals(sum, answer, calculate(sum)) }
    }

    @Test
    fun `leaves other searches alone`() {
        listOf("maps", "2048", "", "+", "-5", "2+", "(2+3", "2+3)", "7/0", "x", "1.2.3+1", "555-", "3 maps + 2", "()", "%5")
            .forEach { assertNull(it, calculate(it)) }
    }
}
