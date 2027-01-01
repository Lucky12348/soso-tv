package tv.own.owntv

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test
    fun followsTheTelevisionWhenItSpeaksFrench() = assertEquals(listOf("fr", "en-US", "en-US", "en-US"), listOf("fr", "en", "ar", null).map(AppLanguage::ofTelevision))
}
