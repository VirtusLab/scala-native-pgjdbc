package java.util

class GregorianCalendar extends Calendar {
  private var zone: TimeZone = TimeZone.getDefault()

  def this(zone: TimeZone) = {
    this()
    this.zone = zone
    setTimeInMillis(System.currentTimeMillis())
  }

  def this(year: Int, month: Int, dayOfMonth: Int) = {
    this()
    set(Calendar.YEAR, year)
    set(Calendar.MONTH, month)
    set(Calendar.DAY_OF_MONTH, dayOfMonth)
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
  }

  def this(
      year: Int,
      month: Int,
      dayOfMonth: Int,
      hourOfDay: Int,
      minute: Int,
      second: Int
  ) = {
    this()
    set(Calendar.YEAR, year)
    set(Calendar.MONTH, month)
    set(Calendar.DAY_OF_MONTH, dayOfMonth)
    set(Calendar.HOUR_OF_DAY, hourOfDay)
    set(Calendar.MINUTE, minute)
    set(Calendar.SECOND, second)
    set(Calendar.MILLISECOND, 0)
  }

  setTimeInMillis(System.currentTimeMillis())

  override def getTimeZone(): TimeZone = zone

  override def setTimeZone(z: TimeZone): Unit = {
    zone = z
    isTimeSet = false
  }

  override def add(field: Int, amount: Int): Unit = {
    field match {
      case Calendar.MILLISECOND =>
        setTimeInMillis(getTimeInMillis() + amount)
      case Calendar.SECOND =>
        setTimeInMillis(getTimeInMillis() + amount.toLong * 1000L)
      case Calendar.MINUTE =>
        setTimeInMillis(getTimeInMillis() + amount.toLong * 60000L)
      case Calendar.HOUR_OF_DAY | Calendar.HOUR =>
        setTimeInMillis(getTimeInMillis() + amount.toLong * 3600000L)
      case Calendar.DAY_OF_MONTH | Calendar.DAY_OF_YEAR |
          Calendar.DAY_OF_WEEK =>
        setTimeInMillis(getTimeInMillis() + amount.toLong * 86400000L)
      case Calendar.MONTH =>
        var m = fields(Calendar.MONTH) + amount
        var y = fields(Calendar.YEAR)
        if (m >= 0) {
          y += m / 12
          m = m % 12
        } else {
          y += (m - 11) / 12
          m = ((m % 12) + 12) % 12
        }
        set(Calendar.YEAR, y)
        set(Calendar.MONTH, m)
      case Calendar.YEAR =>
        set(Calendar.YEAR, fields(Calendar.YEAR) + amount)
      case _ => ()
    }
  }

  override protected def computeTime(): Unit = {
    val zoneOffset = zone.getRawOffset()
    val y = fields(Calendar.YEAR)
    val m = fields(Calendar.MONTH)
    val d = fields(Calendar.DAY_OF_MONTH)

    // Days from epoch to year
    val y0 = y - 1970
    var days =
      365L * y0 + (if (y0 >= 0)
                     (y0 + 1) / 4 - (y0 + 69) / 100 + (y0 + 369) / 400
                   else -((-y0) / 4) + ((-y0 + 30) / 100) - ((-y0 + 330) / 400))

    // Days in months
    val daysInMonths =
      scala.Array(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    val isLeap = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
    if (isLeap) daysInMonths(1) = 29
    var i = 0
    while (i < m) {
      days += daysInMonths(i)
      i += 1
    }
    days += d - 1

    time = days * 86400000L +
      fields(Calendar.HOUR_OF_DAY).toLong * 3600000L +
      fields(Calendar.MINUTE).toLong * 60000L +
      fields(Calendar.SECOND).toLong * 1000L +
      fields(Calendar.MILLISECOND).toLong -
      zoneOffset
    isTimeSet = true
  }

  override protected def computeFields(): Unit = {
    val zoneOffset = zone.getRawOffset()
    val localMillis = time + zoneOffset

    var remaining = localMillis
    val millis = ((remaining % 1000) + 1000).toInt % 1000
    remaining /= 1000
    val secs = ((remaining % 60) + 60).toInt % 60
    remaining /= 60
    val mins = ((remaining % 60) + 60).toInt % 60
    remaining /= 60
    val hours = ((remaining % 24) + 24).toInt % 24
    var totalDays = (if (localMillis >= 0) localMillis / 86400000L
                     else (localMillis - 86399999L) / 86400000L).toInt

    // Calculate year/month/day from total days since epoch
    var y = 1970
    var daysLeft = totalDays

    if (daysLeft >= 0) {
      while (true) {
        val diy = daysInYear(y)
        if (daysLeft < diy) {
          // done
          val (mo, da) = monthDay(y, daysLeft)
          setFieldValues(y, mo, da, hours, mins, secs, millis, totalDays)
          return
        }
        daysLeft -= diy
        y += 1
      }
    } else {
      y = 1969
      while (true) {
        val diy = daysInYear(y)
        daysLeft += diy
        if (daysLeft >= 0) {
          val (mo, da) = monthDay(y, daysLeft)
          setFieldValues(y, mo, da, hours, mins, secs, millis, totalDays)
          return
        }
        y -= 1
      }
    }
  }

  private def setFieldValues(
      year: Int,
      month: Int,
      day: Int,
      hour: Int,
      minute: Int,
      second: Int,
      millis: Int,
      totalDays: Int
  ): Unit = {
    fields(Calendar.YEAR) = year
    fields(Calendar.MONTH) = month
    fields(Calendar.DAY_OF_MONTH) = day + 1
    fields(Calendar.HOUR_OF_DAY) = hour
    fields(Calendar.HOUR) = if (hour > 12) hour - 12 else hour
    fields(Calendar.AM_PM) = if (hour < 12) Calendar.AM else Calendar.PM
    fields(Calendar.MINUTE) = minute
    fields(Calendar.SECOND) = second
    fields(Calendar.MILLISECOND) = millis
    fields(Calendar.DAY_OF_WEEK) =
      ((totalDays % 7 + 7) % 7 + Calendar.THURSDAY) % 7 + 1
    fields(Calendar.ZONE_OFFSET) = zone.getRawOffset()
  }

  private def daysInYear(y: Int): Int =
    if ((y % 4 == 0 && y % 100 != 0) || y % 400 == 0) 366 else 365

  private def monthDay(y: Int, dayOfYear: Int): (Int, Int) = {
    val daysInMonths =
      scala.Array(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    if ((y % 4 == 0 && y % 100 != 0) || y % 400 == 0) daysInMonths(1) = 29
    var d = dayOfYear
    var m = 0
    while (m < 12 && d >= daysInMonths(m)) {
      d -= daysInMonths(m)
      m += 1
    }
    (m, d)
  }
}
