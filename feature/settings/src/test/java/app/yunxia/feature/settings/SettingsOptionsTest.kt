package app.yunxia.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsOptionsTest {
    @Test fun domainIsNormalised() {
        assertEquals(DomainResult.Valid("cdn.example.com"), normalizeDomain(" https://CDN.example.com/path "))
        assertEquals(DomainResult.Valid(null), normalizeDomain("  "))
        assertEquals(DomainResult.Invalid, normalizeDomain("not a domain"))
        assertEquals(DomainResult.Invalid, normalizeDomain("localhost"))
    }

    @Test fun labels() {
        assertEquals("1 GB", downloadConfirmLabel(1024))
        assertEquals("不提醒", downloadConfirmLabel(NeverRemindMb))
        assertEquals("300 MB", downloadConfirmLabel(300))
        assertEquals("5 分钟", AutoLockOptions.labelOf(5))
    }
}
