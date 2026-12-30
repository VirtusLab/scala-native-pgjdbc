/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.text

import java.util.{Calendar, Date, Locale, TimeZone}

import locales.LocalesDb
import locales.cldr.{CalendarPatterns, LDML}

/** Scala Native: a JDK-shaped `java.text.DateFormat`.
  *
  * Tests only (scala-native-jdbc-test-shims): it shadows scala-java-locales' class of the same name, which leaves
  * every instance member unimplemented (no `parse`, no calendar, no time zone). Here, as in the JDK (17), a
  * `DateFormat` owns a `Calendar` and a `NumberFormat`, formats `Date`s and `Number`s (milliseconds) and parses
  * through `parse(String, ParsePosition)`.
  *
  * The factory methods keep scala-java-locales' CLDR pattern lookup (the JDK uses its locale providers); the
  * members of the scala-java-locales companion object are all kept.
  */
// TODO: fix upstream when proven correct
@SerialVersionUID(7218322306649953788L)
abstract class DateFormat protected () extends Format {

  /** The calendar that computes the date-time fields; the JDK initialises it in the subclass constructor. */
  protected var calendar: Calendar = null

  /** The number formatter of the date-time fields. */
  protected var numberFormat: NumberFormat = null

  final def format(obj: AnyRef, toAppendTo: StringBuffer, fieldPosition: FieldPosition): StringBuffer =
    obj match {
      case d: Date   => format(d, toAppendTo, fieldPosition)
      case n: Number => format(new Date(n.longValue()), toAppendTo, fieldPosition)
      case _         => throw new IllegalArgumentException("Cannot format given Object as a Date")
    }

  def format(date: Date, toAppendTo: StringBuffer, fieldPosition: FieldPosition): StringBuffer

  final def format(date: Date): String =
    format(date, new StringBuffer(), DontCareFieldPosition).toString()

  @throws[ParseException]
  def parse(source: String): Date = {
    val pos = new ParsePosition(0)
    val result = parse(source, pos)
    if (pos.getIndex() == 0)
      throw new ParseException("Unparseable date: \"" + source + "\"", pos.getErrorIndex())
    result
  }

  def parse(source: String, pos: ParsePosition): Date

  def parseObject(source: String, pos: ParsePosition): AnyRef = parse(source, pos)

  def setCalendar(newCalendar: Calendar): Unit = this.calendar = newCalendar

  def getCalendar(): Calendar = calendar

  def setNumberFormat(newNumberFormat: NumberFormat): Unit = this.numberFormat = newNumberFormat

  def getNumberFormat(): NumberFormat = numberFormat

  def setTimeZone(zone: TimeZone): Unit = calendar.setTimeZone(zone)

  def getTimeZone(): TimeZone = calendar.getTimeZone()

  def setLenient(lenient: Boolean): Unit = calendar.setLenient(lenient)

  def isLenient(): Boolean = calendar.isLenient()

  override def hashCode(): Int =
    if (numberFormat == null) 0 else numberFormat.hashCode()
  // just enough fields for a reasonable distribution

  override def equals(obj: Any): Boolean = obj match {
    case other: DateFormat if other eq this => true
    case other: DateFormat if other.getClass() == getClass() =>
      // calendar.equivalentTo(other.calendar) // THIS API DOESN'T EXIST YET!
      calendar.getFirstDayOfWeek() == other.calendar.getFirstDayOfWeek() &&
      calendar.getMinimalDaysInFirstWeek() == other.calendar.getMinimalDaysInFirstWeek() &&
      calendar.isLenient() == other.calendar.isLenient() &&
      calendar.getTimeZone().equals(other.calendar.getTimeZone()) &&
      DateFormat.numberFormatsEqual(numberFormat, other.numberFormat)
    case _ => false
  }

  override def clone(): AnyRef = {
    val other = super.clone().asInstanceOf[DateFormat]
    other.calendar = calendar.clone().asInstanceOf[Calendar]
    other.numberFormat = DateFormat.cloneNumberFormat(numberFormat)
    other
  }
}

object DateFormat {
  final val ERA_FIELD: Int = 0
  final val YEAR_FIELD: Int = 1
  final val MONTH_FIELD: Int = 2
  final val DATE_FIELD: Int = 3
  final val HOUR_OF_DAY1_FIELD: Int = 4
  final val HOUR_OF_DAY0_FIELD: Int = 5
  final val MINUTE_FIELD: Int = 6
  final val SECOND_FIELD: Int = 7
  final val MILLISECOND_FIELD: Int = 8
  final val DAY_OF_WEEK_FIELD: Int = 9
  final val DAY_OF_YEAR_FIELD: Int = 10
  final val DAY_OF_WEEK_IN_MONTH_FIELD: Int = 11
  final val WEEK_OF_YEAR_FIELD: Int = 12
  final val WEEK_OF_MONTH_FIELD: Int = 13
  final val AM_PM_FIELD: Int = 14
  final val HOUR1_FIELD: Int = 15
  final val HOUR0_FIELD: Int = 16
  final val TIMEZONE_FIELD: Int = 17

  final val FULL: Int = 0
  final val LONG: Int = 1
  final val MEDIUM: Int = 2
  final val SHORT: Int = 3
  final val DEFAULT: Int = MEDIUM

  private def patternsR(ldml: LDML, get: CalendarPatterns => Option[String]): Option[String] =
    ldml.calendarPatterns.flatMap(get).orElse(ldml.parent.flatMap(patternsR(_, get)))

  /** `numberFormat.equals(other)`. Scala Native: scala-java-locales' `DecimalFormat.equals` throws a
    * NullPointerException (through `Currency.getInstance`) for locales without currency data, and its
    * `toPattern` does not survive a copy, so two DecimalFormats are compared by their symbols and settings.
    */
  private[text] def numberFormatsEqual(a: NumberFormat, b: NumberFormat): Boolean = (a, b) match {
    case (null, null)          => true
    case (null, _) | (_, null) => false
    case (x: DecimalFormat, y: DecimalFormat) =>
      (x eq y) || (x.getDecimalFormatSymbols() == y.getDecimalFormatSymbols() &&
        x.isGroupingUsed() == y.isGroupingUsed() &&
        x.isParseIntegerOnly() == y.isParseIntegerOnly() &&
        x.getMinimumIntegerDigits() == y.getMinimumIntegerDigits() &&
        x.getMaximumIntegerDigits() == y.getMaximumIntegerDigits() &&
        x.getMinimumFractionDigits() == y.getMinimumFractionDigits() &&
        x.getMaximumFractionDigits() == y.getMaximumFractionDigits())
    case (x, y) => x.equals(y)
  }

  /** `numberFormat.clone()`. Scala Native: scala-java-locales' `DecimalFormat.clone` rebuilds the format
    * from `toPattern` and loses the digit counts, so they are copied as well.
    */
  private[text] def cloneNumberFormat(nf: NumberFormat): NumberFormat = nf match {
    case null => null
    case d: DecimalFormat =>
      val c = d.clone().asInstanceOf[DecimalFormat]
      c.setDecimalFormatSymbols(d.getDecimalFormatSymbols())
      c.setMaximumIntegerDigits(d.getMaximumIntegerDigits())
      c.setMinimumIntegerDigits(d.getMinimumIntegerDigits())
      c.setMaximumFractionDigits(d.getMaximumFractionDigits())
      c.setMinimumFractionDigits(d.getMinimumFractionDigits())
      c.setGroupingUsed(d.isGroupingUsed())
      c.setParseIntegerOnly(d.isParseIntegerOnly())
      c
    case other => other.clone().asInstanceOf[NumberFormat]
  }

  /** True for English and for the empty (root) locale. Scala Native's default locale and `Locale.US`, read
    * from code compiled against the JDK, are the empty locale; the JDK shows them as English (en_US).
    */
  private[text] def isEnglish(loc: Locale): Boolean = {
    val language = loc.getLanguage()
    language.isEmpty() || language == "en"
  }

  /** The JDK's English (CLDR) patterns, used for English and when the locale data has none. */
  private val enDatePatterns = Array("EEEE, MMMM d, y", "MMMM d, y", "MMM d, y", "M/d/yy")
  private val enTimePatterns = Array("h:mm:ss a zzzz", "h:mm:ss a z", "h:mm:ss a", "h:mm a")

  /** The date-time pattern for the styles (-1: that part is absent), as the JDK's locale providers give it. */
  private[text] def localePattern(timeStyle: Int, dateStyle: Int, loc: Locale): String = {
    val ldml = if (isEnglish(loc)) None else LocalesDb.ldml(loc)
    val datePtrn =
      if (dateStyle < 0) None
      else ldml.flatMap(patternsR(_, _.datePatterns.get(dateStyle))).orElse(Some(enDatePatterns(dateStyle)))
    val timePtrn =
      if (timeStyle < 0) None
      else ldml.flatMap(patternsR(_, _.timePatterns.get(timeStyle))).orElse(Some(enTimePatterns(timeStyle)))
    (datePtrn, timePtrn) match {
      case (Some(d), Some(t)) => s"$d, $t"
      case (Some(d), None)    => d
      case (None, Some(t))    => t
      case _                  => ""
    }
  }

  private def get(timeStyle0: Int, dateStyle0: Int, flags: Int, loc: Locale): DateFormat = {
    var timeStyle = timeStyle0
    var dateStyle = dateStyle0
    if ((flags & 1) != 0) {
      if (timeStyle < 0 || timeStyle > 3)
        throw new IllegalArgumentException("Illegal time style " + timeStyle)
    } else {
      timeStyle = -1
    }
    if ((flags & 2) != 0) {
      if (dateStyle < 0 || dateStyle > 3)
        throw new IllegalArgumentException("Illegal date style " + dateStyle)
    } else {
      dateStyle = -1
    }
    new SimpleDateFormat(localePattern(timeStyle, dateStyle, loc), loc)
  }

  final def getTimeInstance(): DateFormat =
    get(DEFAULT, 0, 1, Locale.getDefault(Locale.Category.FORMAT))

  final def getTimeInstance(style: Int): DateFormat =
    get(style, 0, 1, Locale.getDefault(Locale.Category.FORMAT))

  final def getTimeInstance(style: Int, aLocale: Locale): DateFormat =
    get(style, 0, 1, aLocale)

  final def getDateInstance(): DateFormat =
    get(0, DEFAULT, 2, Locale.getDefault(Locale.Category.FORMAT))

  final def getDateInstance(style: Int): DateFormat =
    get(0, style, 2, Locale.getDefault(Locale.Category.FORMAT))

  final def getDateInstance(style: Int, aLocale: Locale): DateFormat =
    get(0, style, 2, aLocale)

  final def getDateTimeInstance(): DateFormat =
    get(DEFAULT, DEFAULT, 3, Locale.getDefault(Locale.Category.FORMAT))

  final def getDateTimeInstance(dateStyle: Int, timeStyle: Int): DateFormat =
    get(timeStyle, dateStyle, 3, Locale.getDefault(Locale.Category.FORMAT))

  final def getDateTimeInstance(dateStyle: Int, timeStyle: Int, aLocale: Locale): DateFormat =
    get(timeStyle, dateStyle, 3, aLocale)

  final def getInstance(): DateFormat =
    getDateTimeInstance(SHORT, SHORT)

  def getAvailableLocales(): Array[Locale] = Locale.getAvailableLocales()

  /** Format attributes of a formatted date (`formatToCharacterIterator`, `FieldPosition`).
    *
    * Scala Native: the class is the top-level `DateFormat$Field`, whose binary name is the JDK's nested
    * `java.text.DateFormat$Field`; as a top-level class its companion gets the static forwarders (`MONTH()`
    * etc.) that code compiled against the JDK calls.
    */
  type Field = DateFormat$Field
  val Field: DateFormat$Field.type = DateFormat$Field
}

/** The JDK's `java.text.DateFormat.Field` (see [[DateFormat.Field]]). */
@SerialVersionUID(7441350119349544720L)
class DateFormat$Field protected (name: String, private val calendarField: Int) extends Format.Field(name) {
  def getCalendarField(): Int = calendarField
}

object DateFormat$Field {
  // Maps from Calendar constant (such as Calendar.ERA) to Field constant (such as Field.ERA).
  private val calendarToFieldMapping = new Array[DateFormat$Field](Calendar.FIELD_COUNT)

  // the JDK registers the instances in Field's constructor (only for DateFormat.Field itself)
  private def register(f: DateFormat$Field): DateFormat$Field = {
    if (f.calendarField >= 0) calendarToFieldMapping(f.calendarField) = f
    f
  }

  def ofCalendarField(calendarField: Int): DateFormat$Field = {
    if (calendarField < 0 || calendarField >= calendarToFieldMapping.length)
      throw new IllegalArgumentException("Unknown Calendar constant " + calendarField)
    calendarToFieldMapping(calendarField)
  }

  private def field(name: String, calendarField: Int): DateFormat$Field =
    register(new DateFormat$Field(name, calendarField))

  final val ERA: DateFormat$Field = field("era", Calendar.ERA)
  final val YEAR: DateFormat$Field = field("year", Calendar.YEAR)
  final val MONTH: DateFormat$Field = field("month", Calendar.MONTH)
  final val DAY_OF_MONTH: DateFormat$Field = field("day of month", Calendar.DAY_OF_MONTH)
  final val HOUR_OF_DAY1: DateFormat$Field = field("hour of day 1", -1)
  final val HOUR_OF_DAY0: DateFormat$Field = field("hour of day", Calendar.HOUR_OF_DAY)
  final val MINUTE: DateFormat$Field = field("minute", Calendar.MINUTE)
  final val SECOND: DateFormat$Field = field("second", Calendar.SECOND)
  final val MILLISECOND: DateFormat$Field = field("millisecond", Calendar.MILLISECOND)
  final val DAY_OF_WEEK: DateFormat$Field = field("day of week", Calendar.DAY_OF_WEEK)
  final val DAY_OF_YEAR: DateFormat$Field = field("day of year", Calendar.DAY_OF_YEAR)
  final val DAY_OF_WEEK_IN_MONTH: DateFormat$Field = field("day of week in month", Calendar.DAY_OF_WEEK_IN_MONTH)
  final val WEEK_OF_YEAR: DateFormat$Field = field("week of year", Calendar.WEEK_OF_YEAR)
  final val WEEK_OF_MONTH: DateFormat$Field = field("week of month", Calendar.WEEK_OF_MONTH)
  final val AM_PM: DateFormat$Field = field("am pm", Calendar.AM_PM)
  final val HOUR1: DateFormat$Field = field("hour 1", -1)
  final val HOUR0: DateFormat$Field = field("hour", Calendar.HOUR)
  final val TIME_ZONE: DateFormat$Field = field("time zone", -1)
}

/** A FieldPosition whose updates are ignored (the JDK's `DontCareFieldPosition.INSTANCE`). */
private[text] object DontCareFieldPosition extends FieldPosition(0)
