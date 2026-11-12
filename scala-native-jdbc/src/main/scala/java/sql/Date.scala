package java.sql

class Date(time: Long) extends java.util.Date(time) {

  def this(year: Int, month: Int, day: Int) = {
    this({
      val cal = new java.util.GregorianCalendar(year + 1900, month, day)
      cal.getTimeInMillis()
    })
  }

  override def toString(): String = {
    val cal = new java.util.GregorianCalendar()
    cal.setTimeInMillis(getTime())
    val year = cal.get(java.util.Calendar.YEAR)
    val month = cal.get(java.util.Calendar.MONTH) + 1
    val day = cal.get(java.util.Calendar.DAY_OF_MONTH)
    f"$year%04d-$month%02d-$day%02d"
  }

  def toLocalDate(): java.time.LocalDate =
    java.time.Instant
      .ofEpochMilli(getTime())
      .atZone(java.time.ZoneId.systemDefault())
      .toLocalDate()
}

object Date {
  def valueOf(s: String): Date = {
    val parts = s.trim().split("-")
    if (parts.length != 3)
      throw new IllegalArgumentException("Invalid date format: " + s)
    val year = parts(0).toInt
    val month = parts(1).toInt
    val day = parts(2).toInt
    val ld = java.time.LocalDate.of(year, month, day)
    valueOf(ld)
  }

  def valueOf(date: java.time.LocalDate): Date = {
    val millis = date
      .atStartOfDay(java.time.ZoneId.systemDefault())
      .toInstant()
      .toEpochMilli()
    new Date(millis)
  }
}
