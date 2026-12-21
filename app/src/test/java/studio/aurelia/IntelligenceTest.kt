package studio.aurelia

import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import studio.aurelia.intelligence.*
import studio.aurelia.domain.*

class IntelligenceTest {
    private class Fake(val status:Boolean,val reply:String="bad output"):LocalModel {
        var checks=0
        var prompts=0
        override suspend fun ready():Boolean {checks++;return status}
        override suspend fun respond(prompt:String):String {prompts++;return reply}
    }
    @Test fun optedOutNeverSubmitsText()=runBlocking {
        val fake=Fake(true)
        assertNull(Assistant(fake).suggest(false,Request.Capture,"private",emptyList(),25))
        assertEquals(0,fake.prompts)
        assertEquals(0,fake.checks)
    }
    @Test fun unavailableModelDoesNotAttemptGeneration()=runBlocking {
        val model=Fake(false)
        assertFalse(Assistant(model).available())
        assertNull(Assistant(model).suggest(true,Request.Steps,"task",emptyList(),25))
        assertEquals(0,model.prompts)
    }
    @Test fun invalidOutputFallsBackToManualEditing()=runBlocking {
        val model=Fake(true)
        val task=Task(title="Keep me")
        assertNull(Assistant(model).suggest(true,Request.Rewrite,task.title,listOf(task),25))
        assertEquals("Keep me",task.title)
        assertEquals(1,model.prompts)
    }
    @Test fun structuredResponseCreatesDraftsOnlyAndIgnoresInjectedActions()=runBlocking {
        val model=Fake(true,"""{"tasks":[{"title":"Call Raj","time":"14:00","category":"Personal","remind":true,"done":true,"priority":"Important","delete":true},{"title":"Book ticket","category":"Random"}]}""")
        val draft=Assistant(model).suggest(true,Request.Capture,"Call Raj tomorrow",emptyList(),25) as Draft.Tasks
        assertEquals(2,draft.proposed.size)
        val first=draft.proposed.first()
        assertFalse(first.done)
        assertEquals(14,first.dueAt!!.local().hour)
        assertEquals(Priority.Important,first.priority)
        assertEquals(Importance.Gentle,first.importance)
        assertTrue(draft.proposed.last().inbox)
        assertNull(draft.proposed.last().reminderAt)
    }
    @Test fun matchingCanOnlyProposeKnownArtwork()=runBlocking {
        val unsupported=Assistant(Fake(true,"""{"id":"https://other/art"}"""))
        assertNull(unsupported.suggest(true,Request.Wallpaper,"rain",emptyList(),25))
        val known=Assistant(Fake(true,"""{"id":"monsoon"}"""))
        assertEquals(Draft.Artwork("monsoon"),known.suggest(true,Request.Wallpaper,"rain",emptyList(),25))
    }

    @Test fun modelFailureAndMalformedFieldsKeepManualWorkflowAvailable()=runBlocking {
        val missing=object:LocalModel {
            override suspend fun ready():Boolean=throw NoClassDefFoundError("Model runtime")
            override suspend fun respond(prompt:String):String=error("Generation should not run")
        }
        assertFalse(Assistant(missing).available())
        val invalid=Assistant(Fake(true,"""{"text":null,"tasks":[{"title":{"name":"wrong type"}}],"steps":[null,22]}"""))
        for (request in listOf(Request.Capture,Request.Rewrite,Request.Steps,Request.Focus)) {
            assertNull(invalid.suggest(true,request,"words",emptyList(),25))
        }
        val stringPermission=Assistant(Fake(true,"""{"tasks":[{"title":"Review notes","time":"10:00","remind":"true"}]}"""))
        val draft=stringPermission.suggest(true,Request.Capture,"Review",emptyList(),25) as Draft.Tasks
        assertNull(draft.proposed.single().reminderAt)
    }

    @Test fun onlyOpenTaskIdsCanAppearInTopThree()=runBlocking {
        val choices=List(6) {Task(title="Choice $it",done=it==0,archived=it==1)}
        val response=Assistant(Fake(true,"""{"indexes":[5,99,1,1,1.5,"2",3,0,2]}"""))
        val draft=response.suggest(true,Request.Top,"",choices,25)
        assertEquals(Draft.Top(listOf(choices[3].id,choices[5].id,choices[2].id)),draft)
        assertTrue(choices.none {it.pinnedDay!=null})
    }

    @Test fun stepsAreUnfinishedAndReschedulingPreservesTheReminderRule()=runBlocking {
        val steps=Assistant(Fake(true,"""{"steps":["✓ Read","Read","Write\nnotes","     ",null]}"""))
        val original=Task(title="Finish chapter",dueAt=System.currentTimeMillis()-600_000,alert=Alert.Ten,steps="Read")
        assertEquals(Draft.Text("Read\nWrite notes"),steps.suggest(true,Request.Steps,original.title,listOf(original),25))
        val nextDay=java.time.LocalDate.now().plusDays(1)
        val later=Assistant(Fake(true,"""{"date":"$nextDay","time":"13:00","done":true,"alert":"Off"}"""))
        val draft=later.suggest(true,Request.Reschedule,original.title,listOf(original),25) as Draft.Tasks
        val result=draft.proposed.single()
        assertEquals(original.id,result.id)
        assertFalse(result.done)
        assertEquals(Alert.Ten,result.alert)
        assertEquals(nextDay.at(java.time.LocalTime.of(12,50)),result.reminderAt)
        assertNull(later.suggest(true,Request.Reschedule,result.title,listOf(result),25))
    }
}
