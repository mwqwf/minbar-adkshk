package com.ali.ishaqiyin_admin.data

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Context
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** رفع الدروس بلا خدمة dataSync: وظيفة نقل بمبادرة المستخدم على 14+، وWorkManager دونها. */
@RunWith(RobolectricTestRunner::class)
class LessonUploadSchedulingTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val scheduler: JobScheduler get() = context.getSystemService(JobScheduler::class.java)

    @Before fun signIn() {
        AdminSession.accountKey = { "owner-account" }
        AdminSession.readToken = { "test-session" }
        scheduler.cancelAll()
    }

    @After fun signOut() {
        AdminSession.readToken = { null }
        AdminSession.accountKey = { "" }
        scheduler.cancelAll()
    }

    @Test @Config(sdk = [34])
    fun jobIsUserInitiatedTransferBoundToNetworkAndAccount() {
        val info = LessonUploadJobs.jobInfo(context, "owner-account", lessons = 3)
        assertTrue(info.isUserInitiated)
        assertEquals(LessonUploadJobs.JOB_ID, info.id)
        val network = requireNotNull(info.requiredNetwork)
        assertTrue(network.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        assertTrue(network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        assertEquals(JobInfo.BACKOFF_POLICY_LINEAR, info.backoffPolicy)
        assertEquals(30_000L, info.initialBackoffMillis)
        assertEquals(3 * 8L * 1024 * 1024, info.estimatedNetworkUploadBytes)
        assertEquals("owner-account", info.extras.getString(LessonUploadJobs.KEY_ACCOUNT))
        assertEquals(LessonUploadJobService::class.java.name, info.service.className)
    }

    @Test @Config(sdk = [34])
    fun android14SchedulesOneJobAndNeverReplacesAPendingOne() {
        assertNull(LessonUploadJobs.currentState(context))
        assertTrue(LessonUploadJobs.schedule(context))
        val first = requireNotNull(scheduler.getPendingJob(LessonUploadJobs.JOB_ID))
        assertTrue(first.isUserInitiated)
        assertEquals(WorkInfo.State.ENQUEUED, LessonUploadJobs.currentState(context))
        // إيقاظ ثانٍ (إضافة درس، عودة شبكة) لا يستبدل الوظيفة القائمة.
        assertTrue(LessonUploadJobs.schedule(context))
        assertEquals(1, scheduler.allPendingJobs.size)
        assertTrue(first === scheduler.getPendingJob(LessonUploadJobs.JOB_ID) || first == scheduler.getPendingJob(LessonUploadJobs.JOB_ID))
    }

    @Test @Config(sdk = [34])
    fun signedOutFallsBackWithoutScheduling() {
        AdminSession.accountKey = { "" }
        assertFalse(LessonUploadJobs.schedule(context))
        assertTrue(scheduler.allPendingJobs.isEmpty())
    }

    @Test @Config(sdk = [33])
    fun belowAndroid14StaysOnWorkManager() {
        assertFalse(LessonUploadJobs.schedule(context))
        assertNull(LessonUploadJobs.currentState(context))
        assertTrue(scheduler.allPendingJobs.isEmpty())
    }
}
