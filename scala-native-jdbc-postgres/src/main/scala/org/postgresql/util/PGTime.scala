/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.sql.Time
import java.util.Calendar

/** This class augments the Java built-in Time to allow for explicit setting of
  * the time zone.
  */
class PGTime(time: Long, private var calendar: Calendar | Null)
    extends Time(time) {

  /** Constructs a `PGTime` without a time zone.
    *
    * @param time
    *   milliseconds since January 1, 1970, 00:00:00 GMT; a negative number is
    *   milliseconds before January 1, 1970, 00:00:00 GMT.
    */
  def this(time: Long) = this(time, null)

  /** Sets the calendar object for this time.
    *
    * @param calendar
    *   the calendar object or `null`.
    */
  def setCalendar(calendar: Calendar | Null): Unit =
    this.calendar = calendar

  /** Returns the calendar object for this time.
    *
    * @return
    *   the calendar or `null`.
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
        val pgTime = o.asInstanceOf[PGTime]
        if (calendar != null) calendar.equals(pgTime.calendar)
        else pgTime.calendar == null
    }
  }

  override def clone(): AnyRef = {
    val clone = super.clone().asInstanceOf[PGTime]
    val c = getCalendar()
    if (c != null) {
      clone.setCalendar(c.clone().asInstanceOf[Calendar])
    }
    clone
  }
}

object PGTime {

  /** The serial version UID.
    */
  private val serialVersionUID: Long = 3592492258676494276L
}
