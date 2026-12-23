package com.vknxworks.memoctrl.data.auth

import com.vknxworks.memoctrl.data.auth.VersionPolicy.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

class VersionPolicyTest {
    @Test fun `servers up to 26_11 are accepted, a later month asks`() {
        for ((version, expected) in listOf(
            "0.26.2" to Verdict.TOO_OLD, "0.27.0" to Verdict.SUPPORTED, "v0.31.0" to Verdict.SUPPORTED,
            "26.10-rc.1" to Verdict.SUPPORTED, "26.11.0" to Verdict.SUPPORTED, "26.11.3" to Verdict.SUPPORTED,
            "26.12.0" to Verdict.NEWER, "27.1.0" to Verdict.NEWER, "dev" to Verdict.NEWER, "" to Verdict.TOO_OLD,
        )) assertEquals(version, expected, VersionPolicy.verdict(ServerApi.V1, version))
    }
}
