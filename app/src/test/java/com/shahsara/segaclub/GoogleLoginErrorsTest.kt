package com.shahsara.segaclub

import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleLoginErrorsTest {
    @Test fun distinguishesProviderFromHttpFailure() {
        for (code in listOf(7, 10, 12500, 12501, 12502)) {
            assertTrue(googleDeviceError(code).endsWith("(G-$code)"))
        }
        for (code in listOf(401, 403, 409, 429, 503)) {
            assertTrue(googleServerError(code).endsWith("(S-$code)"))
        }
    }
}
