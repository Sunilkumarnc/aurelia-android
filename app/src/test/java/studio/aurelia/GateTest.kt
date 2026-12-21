package studio.aurelia

import org.junit.Test
import org.junit.Assert.*
import studio.aurelia.domain.*
import java.time.LocalDateTime

class GateTest {
    @Test fun unknownAndSensitiveAppsAreExcludedByDefault() {
        listOf("com.android.dialer","com.android.messaging","com.google.android.apps.maps",
            "com.android.settings","com.android.camera","org.example.bank","org.example.payment",
            "com.example.authenticator","com.android.launcher3","com.android.emergency",
            "com.google.android.marvin.talkback","org.example.unknown","studio.aurelia").forEach {
            assertFalse(it, GateSafety.eligible(it,emptySet()))
        }
        val video="com.google.android.youtube"
        assertTrue(GateSafety.eligible(video,emptySet()))
        assertFalse(GateSafety.eligible(video,setOf(video)))
        assertFalse(GateSafety.eligible(video,emptySet(),true))
    }
    @Test fun eveningAndCustomHoursHandleMidnightAndWeekends() {
        val rule=GateRule("com.netflix.mediaclient","Video",schedule=GateSchedule.Custom,start=1320,end=360)
        val time=LocalDateTime.of(2026,1,30,23,0)
        assertTrue(rule.applies(time))
        assertTrue(rule.applies(time.plusHours(6)))
        assertFalse(rule.applies(time.plusHours(7)))
        assertTrue(rule.copy(schedule=GateSchedule.Evening).applies(time))
        assertFalse(rule.copy(schedule=GateSchedule.Work).applies(time.plusHours(12)))
        assertTrue(rule.copy(schedule=GateSchedule.Work).applies(time.minusHours(12)))
    }
}
