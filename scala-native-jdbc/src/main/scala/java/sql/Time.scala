package java.sql

class Time(time: Long) extends java.util.Date(time) {

  def this(hour: Int, minute: Int, second: Int) = {
    this({
      val cal = new java.util.GregorianCalendar()
      cal.set(java.util.Calendar.HOUR_OF_DAY, hour)
      cal.set(java.util.Calendar.MINUTE, minute)
      cal.set(java.util.Calendar.SECOND, second)
      cal.set(java.util.Calendar.MILLISECOND, 0)
      cal.getTimeInMillis()
    })
  }

  override def toString(): String = {
    val cal = new java.util.GregorianCalendar()
    cal.setTimeInMillis(getTime())
    val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
    val m = cal.get(java.util.Calendar.MINUTE)
    val s = cal.get(java.util.Calendar.SECOND)
    f"$h%02d:$m%02d:$s%02d"
  }

  override def getHours(): Int = {
    val cal = new java.util.GregorianCalendar()
    cal.setTimeInMillis(getTime())
    cal.get(java.util.Calendar.HOUR_OF_DAY)
  }

  override def getMinutes(): Int = {
    val cal = new java.util.GregorianCalendar()
    cal.setTimeInMillis(getTime())
    cal.get(java.util.Calendar.MINUTE)
  }

  override def getSeconds(): Int = {
    val cal = new java.util.GregorianCalendar()
    cal.setTimeInMillis(getTime())
    cal.get(java.util.Calendar.SECOND)
  }

  def toLocalTime(): java.time.LocalTime =
    java.time.Instant
      .ofEpochMilli(getTime())
      .atZone(java.time.ZoneId.systemDefault())
      .toLocalTime()
}

object Time {
  def valueOf(s: String): Time = {
    val parts = s.trim().split(":")
    if (parts.length != 3)
      throw new IllegalArgumentException("Invalid time format: " + s)
    new Time(parts(0).toInt, parts(1).toInt, parts(2).toInt)
  }

  def valueOf(time: java.time.LocalTime): Time = {
    val millis = time
      .atDate(java.time.LocalDate.of(1970, 1, 1))
      .atZone(java.time.ZoneId.systemDefault())
      .toInstant()
      .toEpochMilli()
    new Time(millis)
  }
}
