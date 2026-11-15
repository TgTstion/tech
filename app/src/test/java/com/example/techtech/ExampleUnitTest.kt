package com.example.techtech

import org.junit.Test

import org.junit.Assert.*

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun checker_goodSentence() {
        val problems = SentenceChecker.check("We deployed the new version on Friday.", "deploy")
        assertTrue(problems.isEmpty())
    }

    @Test
    fun checker_noWord() {
        val problems = SentenceChecker.check("We released the new version on Friday.", "deploy")
        assertEquals(1, problems.size)
    }

    @Test
    fun generate_count() {
        assertEquals(4, FakeGenerator.generate("DevOps terms", 4).size)
    }
}
