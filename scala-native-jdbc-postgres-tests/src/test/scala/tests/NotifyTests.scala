/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, SQLException, Statement}
import java.util.Arrays

import org.postgresql.PGConnection
import org.postgresql.PGNotification
import org.postgresql.core.ServerVersion

/**
 * Ported from pgjdbc's NotifyTest.java.
 */
class NotifyTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  conn.test("testNoNotifications") { c =>
    val notifications = c.unwrap(classOf[PGConnection]).getNotifications()
    assertNotNull(notifications)
    assertEquals(notifications.length, 0)
  }

  conn.test("testNotify") { c =>
    val stmt = c.createStatement()
    stmt.executeUpdate("LISTEN mynotification")
    stmt.executeUpdate("NOTIFY mynotification")

    val notifications = c.unwrap(classOf[PGConnection]).getNotifications()
    assertNotNull(notifications)
    assertEquals(notifications.length, 1)
    assertEquals(notifications(0).getName(), "mynotification")
    assertEquals(notifications(0).getParameter(), "")

    stmt.close()
  }

  conn.test("notifyArgument") { c =>
    assume(TestUtil.haveMinimumServerVersion(c, ServerVersion.v9_0))

    val stmt = c.createStatement()
    stmt.executeUpdate("LISTEN mynotification")
    stmt.executeUpdate("NOTIFY mynotification, 'message'")

    val notifications = c.unwrap(classOf[PGConnection]).getNotifications()
    assertNotNull(notifications)
    assertEquals(notifications.length, 1)
    assertEquals(notifications(0).getName(), "mynotification")
    assertEquals(notifications(0).getParameter(), "message")

    stmt.close()
  }

  conn.test("asyncNotify") { c =>
    val stmt = c.createStatement()
    stmt.executeUpdate("LISTEN mynotification")

    // Notify on a separate connection to get an async notify on the first.
    connectAndNotify("mynotification")

    // Wait a bit to let the notify come through
    var notifications: Array[PGNotification] = null
    val connection = c.unwrap(classOf[PGConnection])
    var i = 0
    while i < 3000 do
      notifications = connection.getNotifications()
      if notifications.length > 0 then
        i = 3000 // break
      else
        Thread.sleep(10)
        i += 1

    assertNotNull(
      notifications,
      "Notification is expected to be delivered when subscription was created before sending notification"
    )
    assertEquals(notifications.length, 1)
    assertEquals(notifications(0).getName(), "mynotification")
    assertEquals(notifications(0).getParameter(), "")

    stmt.close()
  }

  conn.test("asyncNotifyWithTimeout") { c =>
    val stmt = c.createStatement()
    stmt.executeUpdate("LISTEN mynotification")

    // Here we let the getNotifications() timeout.
    val startMillis = System.currentTimeMillis()
    val notifications = c.unwrap(classOf[PGConnection]).getNotifications(500)
    val endMillis = System.currentTimeMillis()
    val runtime = endMillis - startMillis
    assertEquals(
      Arrays.asList(notifications*).toString(),
      "[]",
      "There have been notifications, although none have been expected."
    )
    assert(runtime > 450, s"We didn't wait long enough! runtime=$runtime")

    stmt.close()
  }

  conn.test("asyncNotifyWithTimeoutAndMessagesAvailableWhenStartingListening") { c =>
    val stmt = c.createStatement()
    stmt.executeUpdate("LISTEN mynotification")

    // Now we check the case where notifications are already available while we are starting to
    // listen for notifications
    connectAndNotify("mynotification")

    val notifications = c.unwrap(classOf[PGConnection]).getNotifications(10000)
    assertNotNull(notifications)
    assertEquals(notifications.length, 1)
    assertEquals(notifications(0).getName(), "mynotification")
    assertEquals(notifications(0).getParameter(), "")

    stmt.close()
  }

  conn.test("asyncNotifyWithEndlessTimeoutAndMessagesAvailableWhenStartingListening") { c =>
    val stmt = c.createStatement()
    stmt.executeUpdate("LISTEN mynotification")

    // Now we check the case where notifications are already available while we are waiting forever
    connectAndNotify("mynotification")

    val notifications = c.unwrap(classOf[PGConnection]).getNotifications(0)
    assertNotNull(notifications)
    assertEquals(notifications.length, 1)
    assertEquals(notifications(0).getName(), "mynotification")
    assertEquals(notifications(0).getParameter(), "")

    stmt.close()
  }

  conn.test("asyncNotifyWithTimeoutAndMessagesSendAfter") { c =>
    val stmt = c.createStatement()
    stmt.executeUpdate("LISTEN mynotification")

    // Now we check the case where notifications are sent after we have started to listen for
    // notifications
    val t = new Thread(() =>
      try Thread.sleep(200)
      catch case _: InterruptedException => ()
      connectAndNotify("mynotification")
    )
    t.start()

    val notifications = c.unwrap(classOf[PGConnection]).getNotifications(10000)
    assertNotNull(notifications)
    assertEquals(notifications.length, 1)
    assertEquals(notifications(0).getName(), "mynotification")
    assertEquals(notifications(0).getParameter(), "")

    stmt.close()
  }

  conn.test("asyncNotifyWithEndlessTimeoutAndMessagesSendAfter") { c =>
    val stmt = c.createStatement()
    stmt.executeUpdate("LISTEN mynotification")

    // Now we check the case where notifications are sent after we have started to listen for
    // notifications forever
    val t = new Thread(() =>
      try Thread.sleep(200)
      catch case _: InterruptedException => ()
      connectAndNotify("mynotification")
    )
    t.start()

    val notifications = c.unwrap(classOf[PGConnection]).getNotifications(0)
    assertNotNull(notifications)
    assertEquals(notifications.length, 1)
    assertEquals(notifications(0).getName(), "mynotification")
    assertEquals(notifications(0).getParameter(), "")

    stmt.close()
  }

  conn.test("asyncNotifyWithTimeoutAndSocketThatBecomesClosed") { c =>
    val stmt = c.createStatement()
    stmt.executeUpdate("LISTEN mynotification")

    // Here we check what happens when the connection gets closed from another thread.
    val t = new Thread(() =>
      try Thread.sleep(500)
      catch case _: InterruptedException => ()
      try c.close()
      catch case _: SQLException => ()
    )
    t.start()

    intercept[SQLException] {
      c.unwrap(classOf[PGConnection]).getNotifications(40000)
    }

    stmt.close()
  }

  private def connectAndNotify(channel: String): Unit =
    var conn2: Connection = null
    try
      conn2 = TestUtil.openDB()
      val stmt2 = conn2.createStatement()
      stmt2.executeUpdate("NOTIFY " + channel)
      stmt2.close()
    catch
      case e: Exception =>
        throw new RuntimeException(s"Couldn't notify '$channel'.", e)
    finally
      try
        if conn2 != null then conn2.close()
      catch
        case _: SQLException => ()

  private def assertNotNull(obj: Any): Unit =
    assert(obj != null, "Expected non-null value")

  private def assertNotNull(obj: Any, message: String): Unit =
    assert(obj != null, message)
