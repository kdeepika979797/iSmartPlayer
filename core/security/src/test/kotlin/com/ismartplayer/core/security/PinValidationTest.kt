package com.ismartplayer.core.security

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PinValidationTest {

    @Test
    fun isValidPinFormat_acceptsFourToEightDigitsOnly() {
        assertThat(PinManager.isValidPinFormat("1234")).isTrue()
        assertThat(PinManager.isValidPinFormat("12345678")).isTrue()
        assertThat(PinManager.isValidPinFormat("123")).isFalse()
        assertThat(PinManager.isValidPinFormat("123456789")).isFalse()
        assertThat(PinManager.isValidPinFormat("12ab")).isFalse()
        assertThat(PinManager.isValidPinFormat("")).isFalse()
    }
}
