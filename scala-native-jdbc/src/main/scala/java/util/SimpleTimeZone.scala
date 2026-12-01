/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util

/** Scala Native: the fixed-offset subset of the JDK's `SimpleTimeZone`.
  *
  * It shadows scala-java-time's class, which extends that library's `TimeZone` (replaced by our shim).
  * Only the `(rawOffset, ID)` constructor is provided: the DST-rule constructors are not ported.
  */
// TODO: fix upstream when proven correct
@SerialVersionUID(-403250971215465050L)
class SimpleTimeZone(private var rawOffset: Int, ID: String) extends TimeZone {
  setID(ID)

  override def getOffset(era: Int, year: Int, month: Int, day: Int, dayOfWeek: Int, millis: Int): Int = {
    if (era != 0 && era != 1) throw new IllegalArgumentException("Illegal era " + era)
    if (month < 0 || month > 11) throw new IllegalArgumentException("Illegal month " + month)
    if (dayOfWeek < 1 || dayOfWeek > 7) throw new IllegalArgumentException("Illegal day of week " + dayOfWeek)
    if (millis < 0 || millis >= 24 * 60 * 60 * 1000) throw new IllegalArgumentException("Illegal millis " + millis)
    rawOffset
  }

  override def getOffset(date: Long): Int = rawOffset

  override def getRawOffset(): Int = rawOffset

  override def setRawOffset(offsetMillis: Int): Unit = rawOffset = offsetMillis

  override def getDSTSavings(): Int = 0

  override def useDaylightTime(): Boolean = false

  override def observesDaylightTime(): Boolean = false

  override def inDaylightTime(date: Date): Boolean = false

  override def hasSameRules(other: TimeZone): Boolean = other match {
    case s: SimpleTimeZone => rawOffset == s.rawOffset
    case _                 => super.hasSameRules(other)
  }

  override def equals(obj: Any): Boolean = obj match {
    case s: SimpleTimeZone => getID() == s.getID() && rawOffset == s.rawOffset
    case _                 => false
  }

  override def hashCode(): Int = rawOffset

  override def toString(): String =
    getClass().getName() + "[id=" + getID() + ",offset=" + rawOffset + ",dstSavings=0,useDaylight=false]"
}
