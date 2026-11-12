package java.util

abstract class Calendar extends Cloneable with Comparable[Calendar] {
  protected var fields: scala.Array[Int] =
    new scala.Array[Int](Calendar.FIELD_COUNT)
  protected var isSet: scala.Array[Boolean] =
    new scala.Array[Boolean](Calendar.FIELD_COUNT)
  protected var time: Long = 0L
  protected var isTimeSet: Boolean = false

  def get(field: Int): Int = {
    complete()
    fields(field)
  }

  def set(field: Int, value: Int): Unit = {
    fields(field) = value
    isSet(field) = true
    isTimeSet = false
  }

  def set(year: Int, month: Int, date: Int): Unit = {
    set(Calendar.YEAR, year)
    set(Calendar.MONTH, month)
    set(Calendar.DAY_OF_MONTH, date)
  }

  def set(
      year: Int,
      month: Int,
      date: Int,
      hourOfDay: Int,
      minute: Int
  ): Unit = {
    set(year, month, date)
    set(Calendar.HOUR_OF_DAY, hourOfDay)
    set(Calendar.MINUTE, minute)
  }

  def set(
      year: Int,
      month: Int,
      date: Int,
      hourOfDay: Int,
      minute: Int,
      second: Int
  ): Unit = {
    set(year, month, date, hourOfDay, minute)
    set(Calendar.SECOND, second)
  }

  def getTime(): Date = new Date(getTimeInMillis())

  def setTime(date: Date): Unit = setTimeInMillis(date.getTime())

  def getTimeInMillis(): Long = {
    if (!isTimeSet) computeTime()
    time
  }

  def setTimeInMillis(millis: Long): Unit = {
    time = millis
    isTimeSet = true
    computeFields()
  }

  def getTimeZone(): TimeZone

  def setTimeZone(zone: TimeZone): Unit

  def add(field: Int, amount: Int): Unit

  def clear(): Unit = {
    var i = 0
    while (i < Calendar.FIELD_COUNT) {
      fields(i) = 0
      isSet(i) = false
      i += 1
    }
    isTimeSet = false
  }

  def clear(field: Int): Unit = {
    fields(field) = 0
    isSet(field) = false
    isTimeSet = false
  }

  protected def computeTime(): Unit
  protected def computeFields(): Unit

  protected def complete(): Unit = {
    if (!isTimeSet) computeTime()
    computeFields()
  }

  override def compareTo(other: Calendar): Int =
    java.lang.Long.compare(getTimeInMillis(), other.getTimeInMillis())

  override def clone(): AnyRef = {
    val c = super.clone().asInstanceOf[Calendar]
    c.fields = fields.clone()
    c.isSet = isSet.clone()
    c
  }
}

object Calendar {
  final val ERA = 0
  final val YEAR = 1
  final val MONTH = 2
  final val WEEK_OF_YEAR = 3
  final val WEEK_OF_MONTH = 4
  final val DAY_OF_MONTH = 5
  final val DATE = 5
  final val DAY_OF_YEAR = 6
  final val DAY_OF_WEEK = 7
  final val DAY_OF_WEEK_IN_MONTH = 8
  final val AM_PM = 9
  final val HOUR = 10
  final val HOUR_OF_DAY = 11
  final val MINUTE = 12
  final val SECOND = 13
  final val MILLISECOND = 14
  final val ZONE_OFFSET = 15
  final val DST_OFFSET = 16
  final val FIELD_COUNT = 17

  final val SUNDAY = 1
  final val MONDAY = 2
  final val TUESDAY = 3
  final val WEDNESDAY = 4
  final val THURSDAY = 5
  final val FRIDAY = 6
  final val SATURDAY = 7

  final val JANUARY = 0
  final val FEBRUARY = 1
  final val MARCH = 2
  final val APRIL = 3
  final val MAY = 4
  final val JUNE = 5
  final val JULY = 6
  final val AUGUST = 7
  final val SEPTEMBER = 8
  final val OCTOBER = 9
  final val NOVEMBER = 10
  final val DECEMBER = 11

  final val AM = 0
  final val PM = 1

  def getInstance(): Calendar = new GregorianCalendar()
  def getInstance(zone: TimeZone): Calendar = new GregorianCalendar(zone)
  def getInstance(zone: TimeZone, locale: Locale): Calendar =
    new GregorianCalendar(zone)
}
