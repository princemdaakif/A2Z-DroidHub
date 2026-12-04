package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.feature.dns.DnsPresets
import com.example.feature.store.VersionComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read app name from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("A2Z DroidHub", appName)
  }

  @Test
  fun `version comparator detects newer releases`() {
    assertTrue(VersionComparator.isNewer("1.2.0", "v1.3.0"))
    assertFalse(VersionComparator.isNewer("2.0.1", "v2.0.1"))
    assertFalse(VersionComparator.isNewer("2.1.0", "2.0.9"))
  }

  @Test
  fun `dns hostname validation works`() {
    assertTrue(DnsPresets.isValidHostname("dns.adguard-dns.com"))
    assertTrue(DnsPresets.isValidHostname("one.one.one.one"))
    assertFalse(DnsPresets.isValidHostname("not a host"))
    assertFalse(DnsPresets.isValidHostname("http://dns.google"))
  }
}
