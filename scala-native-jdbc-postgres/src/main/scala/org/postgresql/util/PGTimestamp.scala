/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.sql.Timestamp
import java.util.Calendar

/** This class augments the Java built-in Timestamp to allow for explicit setting of the time zone.
  */
class PGTimestamp(time: Long, calendar0: Calendar | Null)
    /** Constructs a <code>PGTimestamp</code> with the given time zone. The integral seconds are stored
      * in the underlying date value; the fractional seconds are stored in the <code>nanos</code> field
      * of the <code>Timestamp</code> object.
      *
      * <p>The calendar object is optional. If absent, the driver will treat the timestamp as
      * <code>timestamp without time zone</code>. When present, the driver will treat the timestamp as
      * a <code>timestamp with time zone</code> using the <code>TimeZone</code> in the calendar object.
      * Furthermore, this calendar will be used instead of the calendar object passed to
      * {@link java.sql.PreparedStatement#setTimestamp(int, Timestamp, Calendar)}.</p>
      *
      * @param time milliseconds since January 1, 1970, 00:00:00 GMT. A negative number is the number
      *        of milliseconds before January 1, 1970, 00:00:00 GMT.
      * @param calendar the calendar object containing the time zone or <code>null</code>.
      * @see Timestamp#Timestamp(long)
      */
    extends Timestamp(time) {

  /** The optional calendar for this timestamp.
    */
  private var calendar: Calendar | Null = calendar0

  /** Constructs a <code>PGTimestamp</code> without a time zone. The integral seconds are stored in
    * the underlying date value; the fractional seconds are stored in the <code>nanos</code> field of
    * the <code>Timestamp</code> object.
    *
    * @param time milliseconds since January 1, 1970, 00:00:00 GMT. A negative number is the number
    *        of milliseconds before January 1, 1970, 00:00:00 GMT.
    * @see Timestamp#Timestamp(long)
    */
  def this(time: Long) = {
    this(time, null)
  }

  /** Sets the calendar object for this timestamp.
    *
    * @param calendar the calendar object or <code>null</code>.
    */
  def setCalendar(calendar: Calendar | Null): Unit = {
    this.calendar = calendar
  }

  /** Returns the calendar object for this timestamp.
    *
    * @return the calendar object or <code>null</code>.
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

    val that = o.asInstanceOf[PGTimestamp]

    if (calendar != null) calendar.equals(that.calendar) else that.calendar == null
  }

  override def clone(): AnyRef = {
    val clone = super.clone().asInstanceOf[PGTimestamp]
    val calendar = getCalendar()
    if (calendar != null) {
      clone.setCalendar(calendar.clone().asInstanceOf[Calendar])
    }
    clone
  }
}

object PGTimestamp {

  /** The serial version UID.
    */
  private val serialVersionUID: Long = -6245623465210738466L
}
