/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.sql.Timestamp
import java.util.Calendar

/** This class augments the Java built-in Timestamp to allow for explicit
  * setting of the time zone.
  */
class PGTimestamp(time: Long, private var calendar: Calendar | Null)
    extends Timestamp(time) {

  /** Constructs a `PGTimestamp` without a time zone. The integral seconds are
    * stored in the underlying date value; the fractional seconds are stored in
    * the `nanos` field of the `Timestamp` object.
    *
    * @param time
    *   milliseconds since January 1, 1970, 00:00:00 GMT. A negative number is
    *   the number of milliseconds before January 1, 1970, 00:00:00 GMT.
    */
  def this(time: Long) = this(time, null)

  /** Sets the calendar object for this timestamp.
    *
    * @param calendar
    *   the calendar object or `null`.
    */
  def setCalendar(calendar: Calendar | Null): Unit =
    this.calendar = calendar

  /** Returns the calendar object for this timestamp.
    *
    * @return
    *   the calendar object or `null`.
    */
  def getCalendar(): Calendar | Null = calendar

  override def hashCode(): Int = {
    val prime = 31
    var result = super.hashCode()
    result = prime * result + (if (calendar == null) 0 else calendar.hashCode())
    result
  }

  override def equals(o: Any): Boolean = {
    if (this.asInstanceOf[AnyRef] eq o.asInstanceOf[AnyRef]) {
      return true
    }
    o match {
      case null                                            => false
      case other: AnyRef if getClass() != other.getClass() => false
      case _                                               =>
        if (!super.equals(o)) return false
        val that = o.asInstanceOf[PGTimestamp]
        if (calendar != null) calendar.equals(that.calendar)
        else that.calendar == null
    }
  }

  override def clone(): AnyRef = {
    val clone = super.clone().asInstanceOf[PGTimestamp]
    val c = getCalendar()
    if (c != null) {
      clone.setCalendar(c.clone().asInstanceOf[Calendar])
    }
    clone
  }
}

object PGTimestamp {

  /** The serial version UID.
    */
  private val serialVersionUID: Long = -6245623465210738466L
}
