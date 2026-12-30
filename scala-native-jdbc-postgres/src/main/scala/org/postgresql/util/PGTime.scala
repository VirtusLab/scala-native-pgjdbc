/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.sql.Time
import java.util.Calendar

/** This class augments the Java built-in Time to allow for explicit setting of the time zone.
  */
class PGTime(time: Long, calendar0: Calendar | Null)
    /** Constructs a <code>PGTime</code> with the given calendar object. The calendar object is
      * optional. If absent, the driver will treat the time as <code>time without time zone</code>.
      * When present, the driver will treat the time as a <code>time with time zone</code> using the
      * <code>TimeZone</code> in the calendar object. Furthermore, this calendar will be used instead
      * of the calendar object passed to {@link PreparedStatement#setTime(int, Time, Calendar)}.
      *
      * @param time milliseconds since January 1, 1970, 00:00:00 GMT; a negative number is milliseconds
      *        before January 1, 1970, 00:00:00 GMT.
      * @param calendar the calendar object containing the time zone or <code>null</code>.
      * @see Time#Time(long)
      */
    extends Time(time) {

  /** The optional calendar for this time.
    */
  private var calendar: Calendar | Null = calendar0

  /** Constructs a <code>PGTime</code> without a time zone.
    *
    * @param time milliseconds since January 1, 1970, 00:00:00 GMT; a negative number is milliseconds
    *        before January 1, 1970, 00:00:00 GMT.
    * @see Time#Time(long)
    */
  def this(time: Long) = {
    this(time, null)
  }

  /** Sets the calendar object for this time.
    *
    * @param calendar the calendar object or <code>null</code>.
    */
  def setCalendar(calendar: Calendar | Null): Unit = {
    this.calendar = calendar
  }

  /** Returns the calendar object for this time.
    *
    * @return the calendar or <code>null</code>.
    */
  def getCalendar(): Calendar | Null = {
    calendar
  }

  override def hashCode(): Int = {
    val prime = 31
    var result = super.hashCode()
    result = prime * result + (if (calendar == null) 0 else calendar.hashCode())
    result
  }

  override def equals(o: Any): Boolean = {
    if (this eq o.asInstanceOf[AnyRef]) {
      return true
    }
    if (o == null || (getClass() ne o.asInstanceOf[AnyRef].getClass())) {
      return false
    }
    if (!super.equals(o)) {
      return false
    }

    val pgTime = o.asInstanceOf[PGTime]

    if (calendar != null) calendar.equals(pgTime.calendar) else pgTime.calendar == null
  }

  override def clone(): AnyRef = {
    val clone = super.clone().asInstanceOf[PGTime]
    val calendar = getCalendar()
    if (calendar != null) {
      clone.setCalendar(calendar.clone().asInstanceOf[Calendar])
    }
    clone
  }
}

object PGTime {

  /** The serial version UID.
    */
  private val serialVersionUID: Long = 3592492258676494276L
}
