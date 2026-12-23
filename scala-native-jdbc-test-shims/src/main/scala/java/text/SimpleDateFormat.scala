/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.text

import java.util.{Calendar, Date, GregorianCalendar, Locale, TimeZone}

import scala.util.boundary
import scala.util.boundary.break

/** Scala Native: a JDK-faithful `java.text.SimpleDateFormat` (JDK 17 behaviour).
  *
  * Tests only (scala-native-jdbc-test-shims): it shadows scala-java-locales' class of the same name, which has no
  * `parse`, leaves most pattern letters unimplemented and reads the date through `java.util.Date` getters that Scala
  * Native's javalib lacks. This is a port of the JDK's `SimpleDateFormat` (and its helper `CalendarBuilder`) over our
  * `java.util.Calendar` and `TimeZone` shims:
  *   - every pattern letter of the JDK (`GyMdkHmsSEDFwWahKzZYuXL`), with the JDK's pattern compiler, quoting
  *     and count rules, for formatting and parsing;
  *   - the calendar takes the default time zone at construction, as in the JDK;
  *   - two-digit years are parsed into the century window starting 80 years before construction.
  *
  * Differences from the JDK, all due to the locale data available on Scala Native:
  *   - names (months, weekdays, eras, AM/PM) come from scala-java-locales' `DateFormatSymbols`, which the JDK
  *     also uses for the GregorianCalendar; when that library has no data for the locale the JDK's English
  *     names are used;
  *   - time zone names (`z`) come from `TimeZone.getDisplayName`, then from a table of the JDK's English
  *     names of common zones, then the JDK's `GMT+hh:mm` fallback;
  *   - numbers are always formatted and parsed with ASCII digits, the way the JDK's integer `DecimalFormat`
  *     does for locales with Latin digits (a `NumberFormat` set with `setNumberFormat` is not consulted);
  *   - `formatToCharacterIterator` returns scala-java-locales' empty iterator.
  */
// TODO: fix upstream when proven correct
@SerialVersionUID(4774881970558875024L)
class SimpleDateFormat(pattern0: String, locale0: Locale) extends DateFormat {
  import SimpleDateFormat._

  if (pattern0 == null || locale0 == null) throw new NullPointerException()

  private var pattern: String = pattern0

  /** True when a negative sign follows a number (true by default in Arabic). */
  private var hasFollowingMinusSign: Boolean = false

  /** The minus sign of the number format. */
  private var minusSign: Char = '-'

  /** True if the standalone form needs to be used. */
  private var forceStandaloneForm: Boolean = false

  /** The compiled pattern. */
  private var compiledPattern: Array[Char] = null

  /** The zero digit of the number format. */
  private val zeroDigit: Char = '0'

  /** The symbols used by this formatter for week names, month names, etc. */
  private var formatData: DateFormatSymbols = null

  /** The start of the 100-year period two-digit years are parsed into. */
  private var defaultCenturyStart: Date = null

  private var defaultCenturyStartYear: Int = 0

  /** The locale used to instantiate this format. */
  private var locale: Locale = locale0

  /** Indicates whether this formatter uses the DateFormatSymbols (set by the user) for names. */
  private var useDateFormatSymbolsFlag: Boolean = false

  // initializeCalendar: the format object must be constructed using the symbols for this zone; however,
  // the calendar uses the current default TimeZone.
  calendar = Calendar.getInstance(locale0)
  formatData = symbolsFor(locale0)
  initialize(locale0)

  def this(pattern: String) = this(pattern, Locale.getDefault(Locale.Category.FORMAT))

  def this() = {
    this("", Locale.getDefault(Locale.Category.FORMAT))
    applyPatternImpl(DateFormat.localePattern(DateFormat.SHORT, DateFormat.SHORT, locale))
  }

  def this(pattern: String, formatSymbols: DateFormatSymbols) = {
    this(
      pattern, {
        if (formatSymbols == null) throw new NullPointerException()
        Locale.getDefault(Locale.Category.FORMAT)
      }
    )
    this.formatData = formatSymbols.clone().asInstanceOf[DateFormatSymbols]
    useDateFormatSymbolsFlag = true
  }

  /* Initialize compiledPattern and numberFormat fields */
  private def initialize(loc: Locale): Unit = {
    // Verify and compile the given pattern.
    compiledPattern = compile(pattern)

    numberFormat =
      try {
        val nf = NumberFormat.getIntegerInstance(loc)
        nf.setGroupingUsed(false)
        nf
      } catch { case _: RuntimeException => null }

    initializeDefaultCentury()
  }

  /** Returns the compiled form of the given pattern. */
  private def compile(pattern: String): Array[Char] = {
    val length = pattern.length()
    var inQuote = false
    val compiledCode = new java.lang.StringBuilder(length * 2)
    var tmpBuffer: java.lang.StringBuilder = null
    var count = 0
    var tagcount = 0
    var lastTag = -1
    var prevTag = -1

    var i = 0
    while (i < length) {
      var c = pattern.charAt(i)
      boundary {
        if (c == '\'') {
          // '' is treated as a single quote regardless of being in a quoted section.
          if ((i + 1) < length) {
            c = pattern.charAt(i + 1)
            if (c == '\'') {
              i += 1
              if (count != 0) {
                encode(lastTag, count, compiledCode)
                tagcount += 1
                prevTag = lastTag
                lastTag = -1
                count = 0
              }
              if (inQuote) tmpBuffer.append(c)
              else compiledCode.append((TAG_QUOTE_ASCII_CHAR << 8 | c).toChar)
              break(())
            }
          }
          if (!inQuote) {
            if (count != 0) {
              encode(lastTag, count, compiledCode)
              tagcount += 1
              prevTag = lastTag
              lastTag = -1
              count = 0
            }
            if (tmpBuffer == null) tmpBuffer = new java.lang.StringBuilder(length)
            else tmpBuffer.setLength(0)
            inQuote = true
          } else {
            val len = tmpBuffer.length()
            if (len == 1) {
              val ch = tmpBuffer.charAt(0)
              if (ch < 128) {
                compiledCode.append((TAG_QUOTE_ASCII_CHAR << 8 | ch).toChar)
              } else {
                compiledCode.append((TAG_QUOTE_CHARS << 8 | 1).toChar)
                compiledCode.append(ch)
              }
            } else {
              encode(TAG_QUOTE_CHARS, len, compiledCode)
              compiledCode.append(tmpBuffer)
            }
            inQuote = false
          }
          break(())
        }
        if (inQuote) {
          tmpBuffer.append(c)
          break(())
        }
        if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z')) {
          if (count != 0) {
            encode(lastTag, count, compiledCode)
            tagcount += 1
            prevTag = lastTag
            lastTag = -1
            count = 0
          }
          if (c < 128) {
            // In most cases, c would be a delimiter, such as ':'.
            compiledCode.append((TAG_QUOTE_ASCII_CHAR << 8 | c).toChar)
          } else {
            // Take any contiguous non-ASCII alphabet characters and put them in a single TAG_QUOTE_CHARS.
            var j = i + 1
            var stop = false
            while (!stop && j < length) {
              val d = pattern.charAt(j)
              if (d == '\'' || (d >= 'a' && d <= 'z' || d >= 'A' && d <= 'Z')) stop = true
              else j += 1
            }
            encode(TAG_QUOTE_CHARS, j - i, compiledCode)
            while (i < j) {
              compiledCode.append(pattern.charAt(i))
              i += 1
            }
            i -= 1
          }
          break(())
        }

        val tag = PATTERN_CHARS.indexOf(c.toInt)
        if (tag == -1)
          throw new IllegalArgumentException("Illegal pattern character '" + c + "'")
        if (lastTag == -1 || lastTag == tag) {
          lastTag = tag
          count += 1
          break(())
        }
        encode(lastTag, count, compiledCode)
        tagcount += 1
        prevTag = lastTag
        lastTag = tag
        count = 1
      }
      i += 1
    }

    if (inQuote) throw new IllegalArgumentException("Unterminated quote")

    if (count != 0) {
      encode(lastTag, count, compiledCode)
      tagcount += 1
      prevTag = lastTag
    }

    forceStandaloneForm = (tagcount == 1 && prevTag == PATTERN_MONTH)

    // Copy the compiled pattern to a char array
    val len = compiledCode.length()
    val r = new Array[Char](len)
    compiledCode.getChars(0, len, r, 0)
    r
  }

  /* Initialize the fields we use to disambiguate ambiguous years. Separate so we can call it from readObject(). */
  private def initializeDefaultCentury(): Unit = {
    calendar.setTimeInMillis(System.currentTimeMillis())
    calendar.add(Calendar.YEAR, -80)
    parseAmbiguousDatesAsAfter(calendar.getTime())
  }

  /* Define one-century window into which to disambiguate dates using two-digit years. */
  private def parseAmbiguousDatesAsAfter(startDate: Date): Unit = {
    defaultCenturyStart = startDate
    calendar.setTime(startDate)
    defaultCenturyStartYear = calendar.get(Calendar.YEAR)
  }

  /** Sets the 100-year period 2-digit years will be interpreted as being in to begin on the date. */
  def set2DigitYearStart(startDate: Date): Unit =
    parseAmbiguousDatesAsAfter(new Date(startDate.getTime()))

  /** Returns the beginning date of the 100-year period 2-digit years are interpreted as being within. */
  def get2DigitYearStart(): Date = new Date(defaultCenturyStart.getTime())

  /** Formats the given Date into a date/time string and appends the result to the given StringBuffer. */
  override def format(date: Date, toAppendTo: StringBuffer, pos: FieldPosition): StringBuffer = {
    pos.setBeginIndex(0)
    pos.setEndIndex(0)
    format(date, toAppendTo, fieldDelegate(pos))
  }

  // Called from Format after creating a FieldDelegate
  private def format(date: Date, toAppendTo: StringBuffer, delegate: FieldDelegate): StringBuffer = {
    // Convert input date to time field list
    calendar.setTime(date)

    val useDateFormatSymbols = this.useDateFormatSymbols()

    var i = 0
    while (i < compiledPattern.length) {
      val tag = compiledPattern(i) >>> 8
      var count = compiledPattern(i) & 0xff
      i += 1
      if (count == 255) {
        count = compiledPattern(i) << 16
        i += 1
        count |= compiledPattern(i)
        i += 1
      }

      tag match {
        case TAG_QUOTE_ASCII_CHAR =>
          toAppendTo.append(count.toChar)
        case TAG_QUOTE_CHARS =>
          toAppendTo.append(compiledPattern, i, count)
          i += count
        case _ =>
          subFormat(tag, count, delegate, toAppendTo, useDateFormatSymbols)
      }
    }
    toAppendTo
  }

  override def formatToCharacterIterator(obj: AnyRef): AttributedCharacterIterator = {
    val sb = new StringBuffer()
    obj match {
      case d: Date   => format(d, sb, NoFieldDelegate)
      case n: Number => format(new Date(n.longValue()), sb, NoFieldDelegate)
      case null =>
        throw new NullPointerException("formatToCharacterIterator must be passed non-null object")
      case _ =>
        throw new IllegalArgumentException("Cannot format given Object as a Date")
    }
    // Scala Native: scala-java-locales has no AttributedString; its Format returns an empty iterator
    super.formatToCharacterIterator(obj)
  }

  /** Private member function that does the real date/time formatting. */
  private def subFormat(
      patternCharIndex0: Int,
      count: Int,
      delegate: FieldDelegate,
      buffer: StringBuffer,
      useDateFormatSymbols: Boolean
  ): Unit = {
    val maxIntCount = Integer.MAX_VALUE
    var current: String = null
    val beginOffset = buffer.length()

    var patternCharIndex = patternCharIndex0
    var field = PATTERN_INDEX_TO_CALENDAR_FIELD(patternCharIndex)
    var value = 0
    if (field == WEEK_YEAR) {
      if (calendar.isWeekDateSupported()) {
        value = calendar.getWeekYear()
      } else {
        // use calendar year 'y' instead
        patternCharIndex = PATTERN_YEAR
        field = PATTERN_INDEX_TO_CALENDAR_FIELD(patternCharIndex)
        value = calendar.get(field)
      }
    } else if (field == ISO_DAY_OF_WEEK) {
      value = toISODayOfWeek(calendar.get(Calendar.DAY_OF_WEEK))
    } else {
      value = calendar.get(field)
    }

    val style = if (count >= 4) Calendar.LONG else Calendar.SHORT
    if (!useDateFormatSymbols && field < Calendar.ZONE_OFFSET && patternCharIndex != PATTERN_MONTH_STANDALONE)
      current = calendarDisplayName(field, style)

    // Note: zeroPaddingNumber() assumes that maxDigits is either 2 or maxIntCount. If we make any changes to
    // this, zeroPaddingNumber() must be fixed.

    patternCharIndex match {
      case PATTERN_ERA => // 'G'
        if (useDateFormatSymbols) {
          val eras = formatData.getEras()
          if (value < eras.length) current = eras(value)
        }
        if (current == null) current = ""

      case PATTERN_WEEK_YEAR | PATTERN_YEAR => // 'Y', 'y'
        if (calendar.isInstanceOf[GregorianCalendar]) {
          if (count != 2) zeroPaddingNumber(value, count, maxIntCount, buffer)
          else zeroPaddingNumber(value, 2, 2, buffer) // clip 1996 to 96
        } else {
          if (current == null)
            zeroPaddingNumber(value, if (style == Calendar.LONG) 1 else count, maxIntCount, buffer)
        }

      case PATTERN_MONTH => // 'M' (context sensitive)
        if (useDateFormatSymbols) {
          if (count >= 4) current = formatData.getMonths()(value)
          else if (count == 3) current = formatData.getShortMonths()(value)
        } else {
          if (count < 3) {
            current = null
          } else if (forceStandaloneForm) {
            current = calendarDisplayName(field, style | 0x8000)
            if (current == null) current = calendarDisplayName(field, style)
          }
        }
        if (current == null) zeroPaddingNumber(value + 1, count, maxIntCount, buffer)

      case PATTERN_MONTH_STANDALONE => // 'L'
        if (locale == null) {
          if (count >= 4) current = formatData.getMonths()(value)
          else if (count == 3) current = formatData.getShortMonths()(value)
        } else {
          if (count >= 3) current = calendarDisplayName(field, style | 0x8000)
        }
        if (current == null) zeroPaddingNumber(value + 1, count, maxIntCount, buffer)

      case PATTERN_HOUR_OF_DAY1 => // 'k' 1-based.  eg, 23:59 + 1 hour =>> 24:59
        if (current == null) {
          if (value == 0)
            zeroPaddingNumber(calendar.getMaximum(Calendar.HOUR_OF_DAY) + 1, count, maxIntCount, buffer)
          else zeroPaddingNumber(value, count, maxIntCount, buffer)
        }

      case PATTERN_DAY_OF_WEEK => // 'E'
        if (useDateFormatSymbols) {
          if (count >= 4) current = formatData.getWeekdays()(value)
          else current = formatData.getShortWeekdays()(value) // count < 4, use abbreviated form if exists
        }

      case PATTERN_AM_PM => // 'a'
        if (useDateFormatSymbols) current = formatData.getAmPmStrings()(value)

      case PATTERN_HOUR1 => // 'h' 1-based.  eg, 11PM + 1 hour =>> 12 AM
        if (current == null) {
          if (value == 0)
            zeroPaddingNumber(calendar.getLeastMaximum(Calendar.HOUR) + 1, count, maxIntCount, buffer)
          else zeroPaddingNumber(value, count, maxIntCount, buffer)
        }

      case PATTERN_ZONE_NAME => // 'z'
        if (current == null) {
          if (isZoneStringsSet()) {
            val zoneStrings = formatData.getZoneStrings()
            val zoneIndex = getZoneIndex(calendar.getTimeZone().getID(), zoneStrings)
            if (zoneIndex == -1) {
              value = calendar.get(Calendar.ZONE_OFFSET) + calendar.get(Calendar.DST_OFFSET)
              buffer.append(toCustomID(value))
            } else {
              var index = if (calendar.get(Calendar.DST_OFFSET) == 0) 1 else 3
              if (count < 4) {
                // Use the short name
                index += 1
              }
              buffer.append(zoneStrings(zoneIndex)(index))
            }
          } else {
            val tz = calendar.getTimeZone()
            val daylight = calendar.get(Calendar.DST_OFFSET) != 0
            val tzstyle = if (count < 4) TimeZone.SHORT else TimeZone.LONG
            buffer.append(zoneDisplayName(tz, daylight, tzstyle))
          }
        }

      case PATTERN_ZONE_VALUE => // 'Z' ("-/+hhmm" form)
        value = (calendar.get(Calendar.ZONE_OFFSET) + calendar.get(Calendar.DST_OFFSET)) / 60000
        var width = 4
        if (value >= 0) buffer.append('+')
        else width += 1
        val num = (value / 60) * 100 + (value % 60)
        sprintf0d(buffer, num, width)

      case PATTERN_ISO_ZONE => // 'X'
        value = calendar.get(Calendar.ZONE_OFFSET) + calendar.get(Calendar.DST_OFFSET)
        if (value == 0) {
          buffer.append('Z')
        } else {
          value /= 60000
          if (value >= 0) {
            buffer.append('+')
          } else {
            buffer.append('-')
            value = -value
          }
          sprintf0d(buffer, value / 60, 2)
          if (count != 1) {
            if (count == 3) buffer.append(':')
            sprintf0d(buffer, value % 60, 2)
          }
        }

      case _ =>
        // case PATTERN_DAY_OF_MONTH:         // 'd'
        // case PATTERN_HOUR_OF_DAY0:         // 'H' 0-based.  eg, 23:59 + 1 hour =>> 00:59
        // case PATTERN_MINUTE:               // 'm'
        // case PATTERN_SECOND:               // 's'
        // case PATTERN_MILLISECOND:          // 'S'
        // case PATTERN_DAY_OF_YEAR:          // 'D'
        // case PATTERN_DAY_OF_WEEK_IN_MONTH: // 'F'
        // case PATTERN_WEEK_OF_YEAR:         // 'w'
        // case PATTERN_WEEK_OF_MONTH:        // 'W'
        // case PATTERN_HOUR0:                // 'K' eg, 11PM + 1 hour =>> 0 AM
        // case PATTERN_ISO_DAY_OF_WEEK:      // 'u' pseudo field, Monday = 1, ..., Sunday = 7
        if (current == null) zeroPaddingNumber(value, count, maxIntCount, buffer)
    } // switch (patternCharIndex)

    if (current != null) buffer.append(current)

    val fieldID = PATTERN_INDEX_TO_DATE_FORMAT_FIELD(patternCharIndex)
    val f = PATTERN_INDEX_TO_DATE_FORMAT_FIELD_ID(patternCharIndex)
    delegate.formatted(fieldID, f, f, beginOffset, buffer.length(), buffer)
  }

  /** Formats a number with the specified minimum and maximum number of digits. */
  private def zeroPaddingNumber(value0: Int, minDigits: Int, maxDigits: Int, buffer: StringBuffer): Unit = {
    var value = value0
    // Optimization for 1, 2 and 4 digit numbers. This should cover most cases of formatting date/time
    // related items. Note: This optimization code assumes that maxDigits is either 2 or Integer.MAX_VALUE
    // (maxIntCount in format()).
    boundary {
      if (value >= 0) {
        if (value < 100 && minDigits >= 1 && minDigits <= 2) {
          if (value < 10) {
            if (minDigits == 2) buffer.append(zeroDigit)
            buffer.append((zeroDigit + value).toChar)
          } else {
            buffer.append((zeroDigit + value / 10).toChar)
            buffer.append((zeroDigit + value % 10).toChar)
          }
          break(())
        } else if (value >= 1000 && value < 10000) {
          if (minDigits == 4) {
            buffer.append((zeroDigit + value / 1000).toChar)
            value %= 1000
            buffer.append((zeroDigit + value / 100).toChar)
            value %= 100
            buffer.append((zeroDigit + value / 10).toChar)
            buffer.append((zeroDigit + value % 10).toChar)
            break(())
          }
          if (minDigits == 2 && maxDigits == 2) {
            zeroPaddingNumber(value % 100, 2, 2, buffer)
            break(())
          }
        }
      }
      // numberFormat.setMinimumIntegerDigits(minDigits); numberFormat.setMaximumIntegerDigits(maxDigits);
      // numberFormat.format((long)value, buffer, DontCareFieldPosition.INSTANCE)
      formatInteger(value.toLong, minDigits, maxDigits, buffer)
    }
  }

  /** Parses text from a string to produce a `Date`. */
  override def parse(text: String, pos: ParsePosition): Date = {
    checkNegativeNumberExpression()

    var start = pos.getIndex()
    val oldStart = start
    val textLength = text.length()

    val ambiguousYear = Array(false)

    val calb = new CalendarBuilder()

    boundary[Date] {
      var i = 0
      while (i < compiledPattern.length) {
        val tag = compiledPattern(i) >>> 8
        var count = compiledPattern(i) & 0xff
        i += 1
        if (count == 255) {
          count = compiledPattern(i) << 16
          i += 1
          count |= compiledPattern(i)
          i += 1
        }

        tag match {
          case TAG_QUOTE_ASCII_CHAR =>
            if (start >= textLength || text.charAt(start) != count.toChar) {
              pos.setIndex(oldStart)
              pos.setErrorIndex(start)
              break(null)
            }
            start += 1

          case TAG_QUOTE_CHARS =>
            while (count > 0) {
              count -= 1
              if (start >= textLength || text.charAt(start) != compiledPattern(i)) {
                pos.setIndex(oldStart)
                pos.setErrorIndex(start)
                break(null)
              }
              i += 1
              start += 1
            }

          case _ =>
            // Peek the next pattern to determine if we need to obey the number of pattern letters for
            // parsing. It's required when parsing contiguous digit text (e.g., "20010704") with a pattern
            // which has no delimiters between fields, like "yyyyMMdd".
            var obeyCount = false

            // In Arabic, a minus sign for a negative number is put after the number. Even in another locale,
            // a minus sign can be put after a number using DateFormat.setNumberFormat(). If both the minus
            // sign and the field-delimiter are '-', subParse() needs to determine whether a '-' after a
            // number in the given text is a delimiter or is a minus sign for the preceding number. We give
            // subParse() a clue based on the information in compiledPattern.
            var useFollowingMinusSignAsDelimiter = false

            if (i < compiledPattern.length) {
              val nextTag = compiledPattern(i) >>> 8
              var nextCount = compiledPattern(i) & 0xff
              obeyCount = shouldObeyCount(nextTag, nextCount)

              if (hasFollowingMinusSign && (nextTag == TAG_QUOTE_ASCII_CHAR || nextTag == TAG_QUOTE_CHARS)) {
                if (nextTag != TAG_QUOTE_ASCII_CHAR) nextCount = compiledPattern(i + 1)
                if (nextCount == minusSign) useFollowingMinusSignAsDelimiter = true
              }
            }
            start = subParse(
              text,
              start,
              tag,
              count,
              obeyCount,
              ambiguousYear,
              pos,
              useFollowingMinusSignAsDelimiter,
              calb
            )
            if (start < 0) {
              pos.setIndex(oldStart)
              break(null)
            }
        }
      }

      // At this point the fields of Calendar have been set.  Calendar will fill in default values for
      // missing fields when the time is computed.

      pos.setIndex(start)

      try {
        var parsedDate = calb.establish(calendar).getTime()
        // If the year value is ambiguous, then the two-digit year == the default start year
        if (ambiguousYear(0)) {
          if (parsedDate.before(defaultCenturyStart))
            parsedDate = calb.addYear(100).establish(calendar).getTime()
        }
        parsedDate
      } catch {
        // An IllegalArgumentException will be thrown by Calendar.getTime() if any fields are out of range,
        // e.g., MONTH == 17.
        case _: IllegalArgumentException =>
          pos.setErrorIndex(start)
          pos.setIndex(oldStart)
          null
      }
    }
  }

  /* If the next tag/pattern is a <Numeric_Field> then the parser should consider the count of digits while
   * parsing the contiguous digits for the current tag/pattern
   */
  private def shouldObeyCount(tag: Int, count: Int): Boolean = tag match {
    case PATTERN_MONTH | PATTERN_MONTH_STANDALONE => count <= 2
    case PATTERN_YEAR | PATTERN_DAY_OF_MONTH | PATTERN_HOUR_OF_DAY1 | PATTERN_HOUR_OF_DAY0 | PATTERN_MINUTE |
        PATTERN_SECOND | PATTERN_MILLISECOND | PATTERN_DAY_OF_YEAR | PATTERN_DAY_OF_WEEK_IN_MONTH |
        PATTERN_WEEK_OF_YEAR | PATTERN_WEEK_OF_MONTH | PATTERN_HOUR1 | PATTERN_HOUR0 | PATTERN_WEEK_YEAR |
        PATTERN_ISO_DAY_OF_WEEK =>
      true
    case _ => false
  }

  /** Private code-size reduction function used by subParse. */
  private def matchString(text: String, start: Int, field: Int, data: Array[String], calb: CalendarBuilder): Int = {
    var i = 0
    val count = data.length

    if (field == Calendar.DAY_OF_WEEK) i = 1

    // There may be multiple strings in the data[] array which begin with the same prefix (e.g., Cerven and
    // Cervenec (June and July) in Czech). We keep track of the longest match, and return that.  Note that
    // this unfortunately requires us to test all array elements.
    var bestMatchLength = 0
    var bestMatch = -1
    while (i < count) {
      val length = data(i).length()
      // Always compare if we have no match yet; otherwise only compare against potentially better matches
      // (longer strings).
      if (length > bestMatchLength && text.regionMatches(true, start, data(i), 0, length)) {
        bestMatch = i
        bestMatchLength = length
      }
      i += 1
    }
    if (bestMatch >= 0) {
      calb.set(field, bestMatch)
      start + bestMatchLength
    } else -start
  }

  /** Performs the same thing as matchString(String, int, int, String[]); this method takes a list of
    * (name, value) pairs instead of a Map (the JDK's map is a HashMap: the longest name wins).
    */
  private def matchString(
      text: String,
      start: Int,
      field: Int,
      data: Array[(String, Int)],
      calb: CalendarBuilder
  ): Int = {
    if (data != null) {
      var bestMatch: (String, Int) = null
      for (entry <- data) {
        val length = entry._1.length()
        if (bestMatch == null || length > bestMatch._1.length()) {
          if (text.regionMatches(true, start, entry._1, 0, length)) bestMatch = entry
        }
      }
      if (bestMatch != null) {
        calb.set(field, bestMatch._2)
        return start + bestMatch._1.length()
      }
    }
    -start
  }

  private def matchZoneString(text: String, start: Int, zoneNames: Array[String]): Int = {
    var i = 1
    while (i <= 4) {
      // Checking long and short zones [1 & 2], and long and short daylight [3 & 4].
      var zoneName = zoneNames(i)
      if (zoneName.isEmpty()) {
        // fill in by retrieving single name
        zoneName = zoneDisplayName(TimeZone.getTimeZone(zoneNames(0)), i >= 3, i % 2)
        zoneNames(i) = zoneName
      }
      if (text.regionMatches(true, start, zoneName, 0, zoneName.length())) return i
      i += 1
    }
    -1
  }

  /** find time zone 'text' matched zoneStrings and set to internal calendar. */
  private def subParseZoneString(text: String, start: Int, calb: CalendarBuilder): Int = {
    var useSameName = false // true if standard and daylight time use the same abbreviation.
    val currentTimeZone = getTimeZone()

    // At this point, check for named time zones by looking through the locale data from the TimeZoneNames
    // strings. Want to be able to parse both short and long forms.
    val zoneStrings = zoneStringsWrapper()
    var zoneIndex = getZoneIndex(currentTimeZone.getID(), zoneStrings)
    var tz: TimeZone = null
    var zoneNames: Array[String] = null
    var nameIndex = 0
    if (zoneIndex != -1) {
      zoneNames = zoneStrings(zoneIndex)
      nameIndex = matchZoneString(text, start, zoneNames)
      if (nameIndex > 0) {
        if (nameIndex <= 2) {
          // Check if the standard name (abbr) and the daylight name are the same.
          useSameName = zoneNames(nameIndex).equalsIgnoreCase(zoneNames(nameIndex + 2))
        }
        tz = TimeZone.getTimeZone(zoneNames(0))
      }
    }
    if (tz == null) {
      zoneIndex = getZoneIndex(TimeZone.getDefault().getID(), zoneStrings)
      if (zoneIndex != -1) {
        zoneNames = zoneStrings(zoneIndex)
        nameIndex = matchZoneString(text, start, zoneNames)
        if (nameIndex > 0) {
          if (nameIndex <= 2) useSameName = zoneNames(nameIndex).equalsIgnoreCase(zoneNames(nameIndex + 2))
          tz = TimeZone.getTimeZone(zoneNames(0))
        }
      }
    }

    if (tz == null) {
      val len = zoneStrings.length
      var i = 0
      while (tz == null && i < len) {
        zoneNames = zoneStrings(i)
        nameIndex = matchZoneString(text, start, zoneNames)
        if (nameIndex > 0) {
          if (nameIndex <= 2) useSameName = zoneNames(nameIndex).equalsIgnoreCase(zoneNames(nameIndex + 2))
          tz = TimeZone.getTimeZone(zoneNames(0))
        }
        i += 1
      }
    }
    if (tz != null) { // Matched any ?
      if (!tz.equals(currentTimeZone)) setTimeZone(tz)
      // If the time zone matched uses the same name (abbreviation) for both standard and daylight time,
      // let the time zone in the Calendar decide which one.
      //
      // Also if tz.getDSTSaving() returns 0 for DST, use tz to determine the local time. (6645292)
      val dstAmount = if (nameIndex >= 3) tz.getDSTSavings() else 0
      if (!(useSameName || (nameIndex >= 3 && dstAmount == 0)))
        calb.clear(Calendar.ZONE_OFFSET).set(Calendar.DST_OFFSET, dstAmount)
      return start + zoneNames(nameIndex).length()
    }
    -start
  }

  /** Parses numeric forms of time zone offset, such as "hh:mm", and sets calb to the parsed value.
    *
    * @return
    *   the updated parsed position, or its negative value to indicate a parsing error
    */
  private def subParseNumericZone(
      text: String,
      start: Int,
      sign: Int,
      count: Int,
      colon: Boolean,
      calb: CalendarBuilder
  ): Int = {
    var index = start

    val parsed =
      try {
        boundary[Boolean] {
          var c = text.charAt(index)
          index += 1
          // Parse hh
          if (!isDigit(c)) break(false)
          var hours = c - '0'
          c = text.charAt(index)
          index += 1
          if (isDigit(c)) {
            hours = hours * 10 + (c - '0')
          } else {
            // If no colon in RFC 822 or 'X' (ISO), two digits are required.
            if (count > 0 || !colon) break(false)
            index -= 1
          }
          if (hours > 23) break(false)
          var minutes = 0
          if (count != 1) {
            // Proceed with parsing mm
            c = text.charAt(index)
            index += 1
            if (colon) {
              if (c != ':') break(false)
              c = text.charAt(index)
              index += 1
            }
            if (!isDigit(c)) break(false)
            minutes = c - '0'
            c = text.charAt(index)
            index += 1
            if (!isDigit(c)) break(false)
            minutes = minutes * 10 + (c - '0')
            if (minutes > 59) break(false)
          }
          minutes += hours * 60
          calb.set(Calendar.ZONE_OFFSET, minutes * MILLIS_PER_MINUTE * sign).set(Calendar.DST_OFFSET, 0)
          true
        }
      } catch {
        case _: IndexOutOfBoundsException => false
      }
    if (parsed) index
    else 1 - index // -(index - 1)
  }

  private def isDigit(c: Char): Boolean = c >= '0' && c <= '9'

  /** Private member function that converts the parsed date strings into timeFields. Returns -start (for
    * ParsePosition) if failed.
    */
  private def subParse(
      text: String,
      start: Int,
      patternCharIndex0: Int,
      count: Int,
      obeyCount: Boolean,
      ambiguousYear: Array[Boolean],
      origPos: ParsePosition,
      useFollowingMinusSignAsDelimiter: Boolean,
      calb: CalendarBuilder
  ): Int = {
    var number: Number = null
    var value = 0
    val pos = new ParsePosition(0)
    pos.setIndex(start)
    var patternCharIndex = patternCharIndex0
    if (patternCharIndex == PATTERN_WEEK_YEAR && !calendar.isWeekDateSupported()) {
      // use calendar year 'y' instead
      patternCharIndex = PATTERN_YEAR
    }
    val field = PATTERN_INDEX_TO_CALENDAR_FIELD(patternCharIndex)

    // If there are any spaces here, skip over them.  If we hit the end of the string, then fail.
    var skipping = true
    while (skipping) {
      if (pos.getIndex() >= text.length()) {
        origPos.setErrorIndex(start)
        return -1
      }
      val c = text.charAt(pos.getIndex())
      if (c != ' ' && c != '\t') skipping = false
      else pos.setIndex(pos.getIndex() + 1)
    }
    // Remember the actual start index
    val actualStart = pos.getIndex()

    // parsing: returns the new position, or ParsingFailed for `break parsing`
    val result = boundary[Int] {
      // We handle a few special cases here where we need to parse a number value.  We handle further, more
      // generic cases below.  We need to handle some of them here because some fields require extra
      // processing on the parsed value.
      if (
        patternCharIndex == PATTERN_HOUR_OF_DAY1 ||
        patternCharIndex == PATTERN_HOUR1 ||
        (patternCharIndex == PATTERN_MONTH && count <= 2) ||
        (patternCharIndex == PATTERN_MONTH_STANDALONE && count <= 2) ||
        patternCharIndex == PATTERN_YEAR ||
        patternCharIndex == PATTERN_WEEK_YEAR
      ) {
        // It would be good to unify this with the obeyCount logic below, but that's going to be difficult.
        if (obeyCount) {
          if ((start + count) > text.length()) break(ParsingFailed)
          number = parseNumber(text.substring(0, start + count), pos)
        } else {
          number = parseNumber(text, pos)
        }
        if (number == null) {
          if (patternCharIndex != PATTERN_YEAR || calendar.isInstanceOf[GregorianCalendar])
            break(ParsingFailed)
        } else {
          value = number.intValue()

          if (
            useFollowingMinusSignAsDelimiter && (value < 0) &&
            (((pos.getIndex() < text.length()) && (text.charAt(pos.getIndex()) != minusSign)) ||
              ((pos.getIndex() == text.length()) && (text.charAt(pos.getIndex() - 1) == minusSign)))
          ) {
            value = -value
            pos.setIndex(pos.getIndex() - 1)
          }
        }
      }

      val useDateFormatSymbols = this.useDateFormatSymbols()

      var index = 0
      patternCharIndex match {
        case PATTERN_ERA => // 'G'
          if (useDateFormatSymbols) {
            index = matchString(text, start, Calendar.ERA, formatData.getEras(), calb)
            if (index > 0) break(index)
          } else {
            val map = getDisplayNamesMap(field)
            index = matchString(text, start, field, map, calb)
            if (index > 0) break(index)
          }
          ParsingFailed

        case PATTERN_WEEK_YEAR | PATTERN_YEAR => // 'Y', 'y'
          if (!calendar.isInstanceOf[GregorianCalendar]) {
            // calendar might have text representations for year values, such as "元" in
            // JapaneseImperialCalendar.
            val style = if (count >= 4) Calendar.LONG else Calendar.SHORT
            val map = calendarDisplayNames(field, style)
            if (map != null) {
              index = matchString(text, start, field, map, calb)
              if (index > 0) break(index)
            }
            calb.set(field, value)
            break(pos.getIndex())
          }

          // If there are 3 or more YEAR pattern characters, this indicates that the year value is to be
          // treated literally, without any two-digit year adjustments (e.g., from "01" to 2001).  Otherwise
          // we made adjustments to place the 2-digit year in the proper century, for parsed strings from
          // "00" to "99".  Any other string is treated literally:  "2250", "-1", "1", "002".
          if (
            count <= 2 && (pos.getIndex() - actualStart) == 2
            && Character.isDigit(text.charAt(actualStart))
            && Character.isDigit(text.charAt(actualStart + 1))
          ) {
            // Assume for example that the defaultCenturyStart is 6/18/1903. This means that two-digit years
            // will be forced into the range 6/18/1903 to 6/17/2003.  As a result, years 00, 01, and 02
            // correspond to 2000, 2001, and 2002.  Years 04, 05, etc. correspond to 1904, 1905, etc.  If the
            // year is 03, then it is 2003 if the other fields specify a date before 6/18, or 1903 if they
            // specify a date afterwards.  As a result, 03 is an ambiguous year.  All other two-digit years
            // are unambiguous.
            val ambiguousTwoDigitYear = defaultCenturyStartYear % 100
            ambiguousYear(0) = value == ambiguousTwoDigitYear
            value += (defaultCenturyStartYear / 100) * 100 +
              (if (value < ambiguousTwoDigitYear) 100 else 0)
          }
          calb.set(field, value)
          pos.getIndex()

        case PATTERN_MONTH => // 'M'
          if (count <= 2) { // i.e., M or MM.
            // Don't want to parse the month if it is a string while pattern uses numeric style: M or MM.
            // [We computed 'value' above.]
            calb.set(Calendar.MONTH, value - 1)
            break(pos.getIndex())
          }

          if (useDateFormatSymbols) {
            // count >= 3 // i.e., MMM or MMMM
            // Want to be able to parse both short and long forms.
            // Try count == 4 first:
            val newStart = matchString(text, start, Calendar.MONTH, formatData.getMonths(), calb)
            if (newStart > 0) break(newStart)
            // count == 4 failed, now try count == 3
            index = matchString(text, start, Calendar.MONTH, formatData.getShortMonths(), calb)
            if (index > 0) break(index)
          } else {
            val map = getDisplayContextNamesMap(field)
            index = matchString(text, start, field, map, calb)
            if (index > 0) break(index)
          }
          ParsingFailed

        case PATTERN_MONTH_STANDALONE => // 'L'
          if (count <= 2) {
            // Don't want to parse the month if it is a string while pattern uses numeric style: L or LL
            // [we computed 'value' above.]
            calb.set(Calendar.MONTH, value - 1)
            break(pos.getIndex())
          }
          val maps = getDisplayNamesMap(field)
          index = matchString(text, start, field, maps, calb)
          if (index > 0) break(index)
          ParsingFailed

        case PATTERN_HOUR_OF_DAY1 => // 'k' 1-based.  eg, 23:59 + 1 hour =>> 24:59
          if (!isLenient()) {
            // Validate the hour value in non-lenient
            if (value < 1 || value > 24) break(ParsingFailed)
          }
          // [We computed 'value' above.]
          if (value == calendar.getMaximum(Calendar.HOUR_OF_DAY) + 1) value = 0
          calb.set(Calendar.HOUR_OF_DAY, value)
          pos.getIndex()

        case PATTERN_DAY_OF_WEEK => // 'E'
          if (useDateFormatSymbols) {
            // Want to be able to parse both short and long forms.
            // Try count == 4 (DDDD) first:
            val newStart = matchString(text, start, Calendar.DAY_OF_WEEK, formatData.getWeekdays(), calb)
            if (newStart > 0) break(newStart)
            // DDDD failed, now try DDD
            index = matchString(text, start, Calendar.DAY_OF_WEEK, formatData.getShortWeekdays(), calb)
            if (index > 0) break(index)
          } else {
            for (style <- Array(Calendar.LONG, Calendar.SHORT)) {
              val map = calendarDisplayNames(field, style)
              index = matchString(text, start, field, map, calb)
              if (index > 0) break(index)
            }
          }
          ParsingFailed

        case PATTERN_AM_PM => // 'a'
          if (useDateFormatSymbols) {
            index = matchString(text, start, Calendar.AM_PM, formatData.getAmPmStrings(), calb)
            if (index > 0) break(index)
          } else {
            val map = getDisplayNamesMap(field)
            index = matchString(text, start, field, map, calb)
            if (index > 0) break(index)
          }
          ParsingFailed

        case PATTERN_HOUR1 => // 'h' 1-based.  eg, 11PM + 1 hour =>> 12 AM
          if (!isLenient()) {
            // Validate the hour value in non-lenient
            if (value < 1 || value > 12) break(ParsingFailed)
          }
          // [We computed 'value' above.]
          if (value == calendar.getLeastMaximum(Calendar.HOUR) + 1) value = 0
          calb.set(Calendar.HOUR, value)
          pos.getIndex()

        case PATTERN_ZONE_NAME | PATTERN_ZONE_VALUE => // 'z', 'Z'
          var sign = 0
          try {
            var c = text.charAt(pos.getIndex())
            if (c == '+') sign = 1
            else if (c == '-') sign = -1
            if (sign == 0) {
              // Try parsing a custom time zone "GMT+hh:mm" or "GMT".
              if (
                (c == 'G' || c == 'g')
                && (text.length() - start) >= GMT.length()
                && text.regionMatches(true, start, GMT, 0, GMT.length())
              ) {
                pos.setIndex(start + GMT.length())

                if ((text.length() - pos.getIndex()) > 0) {
                  c = text.charAt(pos.getIndex())
                  if (c == '+') sign = 1
                  else if (c == '-') sign = -1
                }

                if (sign == 0) { /* "GMT" without offset */
                  calb.set(Calendar.ZONE_OFFSET, 0).set(Calendar.DST_OFFSET, 0)
                  break(pos.getIndex())
                }

                // Parse the rest as "hh:mm"
                pos.setIndex(pos.getIndex() + 1)
                val i = subParseNumericZone(text, pos.getIndex(), sign, 0, true, calb)
                if (i > 0) break(i)
                pos.setIndex(-i)
              } else {
                // Try parsing the text as a time zone name or abbreviation.
                val i = subParseZoneString(text, pos.getIndex(), calb)
                if (i > 0) break(i)
                pos.setIndex(-i)
              }
            } else {
              // Parse the rest as "hhmm" (RFC 822)
              pos.setIndex(pos.getIndex() + 1)
              val i = subParseNumericZone(text, pos.getIndex(), sign, 0, false, calb)
              if (i > 0) break(i)
              pos.setIndex(-i)
            }
          } catch {
            case _: IndexOutOfBoundsException =>
          }
          ParsingFailed

        case PATTERN_ISO_ZONE => // 'X'
          if ((text.length() - pos.getIndex()) <= 0) break(ParsingFailed)

          var sign = 0
          val c = text.charAt(pos.getIndex())
          if (c == 'Z') {
            calb.set(Calendar.ZONE_OFFSET, 0).set(Calendar.DST_OFFSET, 0)
            pos.setIndex(pos.getIndex() + 1)
            break(pos.getIndex())
          }

          // parse text as "+/-hh[[:]mm]" based on count
          if (c == '+') {
            sign = 1
          } else if (c == '-') {
            sign = -1
          } else {
            pos.setIndex(pos.getIndex() + 1)
            break(ParsingFailed)
          }
          pos.setIndex(pos.getIndex() + 1)
          val i = subParseNumericZone(text, pos.getIndex(), sign, count, count == 3, calb)
          if (i > 0) break(i)
          pos.setIndex(-i)
          ParsingFailed

        case _ =>
          // case PATTERN_DAY_OF_MONTH:         // 'd'
          // case PATTERN_HOUR_OF_DAY0:         // 'H' 0-based.  eg, 23:59 + 1 hour =>> 00:59
          // case PATTERN_MINUTE:               // 'm'
          // case PATTERN_SECOND:               // 's'
          // case PATTERN_MILLISECOND:          // 'S'
          // case PATTERN_DAY_OF_YEAR:          // 'D'
          // case PATTERN_DAY_OF_WEEK_IN_MONTH: // 'F'
          // case PATTERN_WEEK_OF_YEAR:         // 'w'
          // case PATTERN_WEEK_OF_MONTH:        // 'W'
          // case PATTERN_HOUR0:                // 'K' 0-based.  eg, 11PM + 1 hour =>> 0 AM
          // case PATTERN_ISO_DAY_OF_WEEK:      // 'u' (pseudo field);

          // Handle "generic" fields
          if (obeyCount) {
            if ((start + count) > text.length()) break(ParsingFailed)
            number = parseNumber(text.substring(0, start + count), pos)
          } else {
            number = parseNumber(text, pos)
          }
          if (number != null) {
            value = number.intValue()

            if (
              useFollowingMinusSignAsDelimiter && (value < 0) &&
              (((pos.getIndex() < text.length()) && (text.charAt(pos.getIndex()) != minusSign)) ||
                ((pos.getIndex() == text.length()) && (text.charAt(pos.getIndex() - 1) == minusSign)))
            ) {
              value = -value
              pos.setIndex(pos.getIndex() - 1)
            }

            calb.set(field, value)
            break(pos.getIndex())
          }
          ParsingFailed
      }
    }

    if (result != ParsingFailed) result
    else {
      // Parsing failed.
      origPos.setErrorIndex(pos.getIndex())
      -1
    }
  }

  /** Returns true if the DateFormatSymbols has been set explicitly or locale is null. */
  private def useDateFormatSymbols(): Boolean = useDateFormatSymbolsFlag || locale == null

  /** Translates a pattern, mapping each character in the from string to the corresponding character in the
    * to string.
    */
  private def translatePattern(pattern: String, from: String, to: String): String = {
    val result = new java.lang.StringBuilder()
    var inQuote = false
    var i = 0
    while (i < pattern.length()) {
      var c = pattern.charAt(i)
      if (inQuote) {
        if (c == '\'') inQuote = false
      } else {
        if (c == '\'') {
          inQuote = true
        } else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
          val ci = from.indexOf(c.toInt)
          if (ci >= 0) {
            // patternChars is longer than localPatternChars due to serialization compatibility. The pattern
            // letters unsupported by localPatternChars pass through.
            if (ci < to.length()) c = to.charAt(ci)
          } else {
            throw new IllegalArgumentException("Illegal pattern  character '" + c + "'")
          }
        }
      }
      result.append(c)
      i += 1
    }
    if (inQuote) throw new IllegalArgumentException("Unfinished quote in pattern")
    result.toString()
  }

  /** Returns a pattern string describing this date format. */
  def toPattern(): String = pattern

  /** Returns a localized pattern string describing this date format. */
  def toLocalizedPattern(): String =
    translatePattern(pattern, PATTERN_CHARS, localPatternChars())

  /** Applies the given pattern string to this date format. */
  def applyPattern(pattern: String): Unit = applyPatternImpl(pattern)

  private def applyPatternImpl(pattern: String): Unit = {
    compiledPattern = compile(pattern)
    this.pattern = pattern
  }

  /** Applies the given localized pattern string to this date format. */
  def applyLocalizedPattern(pattern: String): Unit = {
    val p = translatePattern(pattern, localPatternChars(), PATTERN_CHARS)
    compiledPattern = compile(p)
    this.pattern = p
  }

  /** Gets a copy of the date and time format symbols of this date format. */
  def getDateFormatSymbols(): DateFormatSymbols = formatData.clone().asInstanceOf[DateFormatSymbols]

  /** Sets the date and time format symbols of this date format. */
  def setDateFormatSymbols(newFormatSymbols: DateFormatSymbols): Unit = {
    this.formatData = newFormatSymbols.clone().asInstanceOf[DateFormatSymbols]
    useDateFormatSymbolsFlag = true
  }

  /** Creates a copy of this `SimpleDateFormat`. This also clones the format's date format symbols. */
  override def clone(): AnyRef = {
    val other = super.clone().asInstanceOf[SimpleDateFormat]
    other.formatData = formatData.clone().asInstanceOf[DateFormatSymbols]
    other
  }

  /** Returns the hash code value for this `SimpleDateFormat` object. */
  override def hashCode(): Int = pattern.hashCode()
  // just enough fields for a reasonable distribution

  /** Compares the given object with this `SimpleDateFormat` for equality. */
  override def equals(obj: Any): Boolean = {
    if (!super.equals(obj)) false // super does class check
    else {
      val that = obj.asInstanceOf[SimpleDateFormat]
      pattern.equals(that.pattern) && formatData.equals(that.formatData)
    }
  }

  /** Analyze the negative subpattern of DecimalFormat and set/update values as necessary. */
  private def checkNegativeNumberExpression(): Unit = {
    // Scala Native: numbers are parsed with the JDK's default integer format ("-" prefix, no suffix), whose
    // negative subpattern never has a following minus sign
    hasFollowingMinusSign = false
    minusSign = '-'
  }

  // ------------------------------------------------------------------ locale data

  /** The JDK's `Calendar.getDisplayName` for the GregorianCalendar: names of ERA, MONTH, DAY_OF_WEEK and
    * AM_PM from the locale's `DateFormatSymbols`, null for the other fields.
    */
  private def calendarDisplayName(field: Int, style: Int): String = {
    val strings = fieldStrings(field, style)
    if (strings == null) null
    else {
      val fieldValue = calendar.get(field)
      if (fieldValue >= 0 && fieldValue < strings.length) strings(fieldValue) else null
    }
  }

  /** The JDK's `Calendar.getDisplayNames`: the non-empty names of a field and their values. */
  private def calendarDisplayNames(field: Int, style: Int): Array[(String, Int)] = {
    val strings = fieldStrings(field, style)
    if (strings == null) null
    else {
      val b = Array.newBuilder[(String, Int)]
      var i = 0
      while (i < strings.length) {
        if (strings(i) != null && strings(i).length() > 0) b += ((strings(i), i))
        i += 1
      }
      b.result()
    }
  }

  private def fieldStrings(field: Int, style: Int): Array[String] = {
    val baseStyle = style & ~0x8000 // the standalone forms are the format forms in this locale data
    field match {
      case Calendar.ERA         => formatData.getEras()
      case Calendar.MONTH       => if (baseStyle == Calendar.LONG) formatData.getMonths() else formatData.getShortMonths()
      case Calendar.DAY_OF_WEEK =>
        if (baseStyle == Calendar.LONG) formatData.getWeekdays() else formatData.getShortWeekdays()
      case Calendar.AM_PM => formatData.getAmPmStrings()
      case _              => null
    }
  }

  private def getDisplayNamesMap(field: Int): Array[(String, Int)] = {
    // Get all SHORT and LONG styles (avoid NARROW styles).
    val styles = Array(Calendar.SHORT_FORMAT, Calendar.SHORT_STANDALONE, Calendar.LONG_FORMAT, Calendar.LONG_STANDALONE)
    styles.flatMap(s => Option(calendarDisplayNames(field, s)).getOrElse(Array.empty[(String, Int)]))
  }

  private def getDisplayContextNamesMap(field: Int): Array[(String, Int)] = {
    val short = calendarDisplayNames(
      field,
      if (forceStandaloneForm) Calendar.SHORT_STANDALONE else Calendar.SHORT_FORMAT
    )
    // Get the LONG style
    val long = calendarDisplayNames(
      field,
      if (forceStandaloneForm) Calendar.LONG_STANDALONE else Calendar.LONG_FORMAT
    )
    if (long != null) short ++ long else short
  }

  private def localPatternChars(): String = {
    val l = formatData.getLocalPatternChars()
    if (l == null || l.isEmpty()) PATTERN_CHARS else l
  }

  /** True when the zone names were set on the symbols (the JDK's `DateFormatSymbols.isZoneStringsSet`). */
  private def isZoneStringsSet(): Boolean = formatData.getZoneStrings().length > 0

  /** The zone names to parse with (the JDK's `DateFormatSymbols.getZoneStringsWrapper`). */
  private def zoneStringsWrapper(): Array[Array[String]] =
    if (isZoneStringsSet()) formatData.getZoneStrings()
    else KnownZoneNames.map(_.clone())

  private def zoneDisplayName(tz: TimeZone, daylight: Boolean, style: Int): String =
    SimpleDateFormat.zoneDisplayName(tz, daylight, style, if (locale == null) Locale.getDefault() else locale)

  // ------------------------------------------------------------------ field positions

  private def fieldDelegate(pos: FieldPosition): FieldDelegate =
    if (pos eq DontCareFieldPosition) NoFieldDelegate
    else new FieldPositionDelegate(pos)
}

object SimpleDateFormat {

  /** Pattern letters, in the order of the JDK's `DateFormatSymbols.patternChars`. */
  private final val PATTERN_CHARS = "GyMdkHmsSEDFwWahKzZYuXL"

  private final val PATTERN_ERA = 0 // G
  private final val PATTERN_YEAR = 1 // y
  private final val PATTERN_MONTH = 2 // M
  private final val PATTERN_DAY_OF_MONTH = 3 // d
  private final val PATTERN_HOUR_OF_DAY1 = 4 // k
  private final val PATTERN_HOUR_OF_DAY0 = 5 // H
  private final val PATTERN_MINUTE = 6 // m
  private final val PATTERN_SECOND = 7 // s
  private final val PATTERN_MILLISECOND = 8 // S
  private final val PATTERN_DAY_OF_WEEK = 9 // E
  private final val PATTERN_DAY_OF_YEAR = 10 // D
  private final val PATTERN_DAY_OF_WEEK_IN_MONTH = 11 // F
  private final val PATTERN_WEEK_OF_YEAR = 12 // w
  private final val PATTERN_WEEK_OF_MONTH = 13 // W
  private final val PATTERN_AM_PM = 14 // a
  private final val PATTERN_HOUR1 = 15 // h
  private final val PATTERN_HOUR0 = 16 // K
  private final val PATTERN_ZONE_NAME = 17 // z
  private final val PATTERN_ZONE_VALUE = 18 // Z
  private final val PATTERN_WEEK_YEAR = 19 // Y
  private final val PATTERN_ISO_DAY_OF_WEEK = 20 // u
  private final val PATTERN_ISO_ZONE = 21 // X
  private final val PATTERN_MONTH_STANDALONE = 22 // L

  // Tags for the compiled pattern.
  private final val TAG_QUOTE_ASCII_CHAR = 100
  private final val TAG_QUOTE_CHARS = 101

  private final val MILLIS_PER_MINUTE = 60 * 1000

  // For time zones that have no names, use strings GMT+minutes and GMT-minutes. For instance, in France the
  // time zone is GMT+60.
  private final val GMT = "GMT"

  /** subParse's marker for a failed `parsing` block. */
  private final val ParsingFailed = Int.MinValue

  // CalendarBuilder's pseudo fields
  private final val WEEK_YEAR = Calendar.FIELD_COUNT
  private final val ISO_DAY_OF_WEEK = 1000

  // Map index into pattern character string to Calendar field number
  private val PATTERN_INDEX_TO_CALENDAR_FIELD: Array[Int] = Array(
    Calendar.ERA,
    Calendar.YEAR,
    Calendar.MONTH,
    Calendar.DATE,
    Calendar.HOUR_OF_DAY,
    Calendar.HOUR_OF_DAY,
    Calendar.MINUTE,
    Calendar.SECOND,
    Calendar.MILLISECOND,
    Calendar.DAY_OF_WEEK,
    Calendar.DAY_OF_YEAR,
    Calendar.DAY_OF_WEEK_IN_MONTH,
    Calendar.WEEK_OF_YEAR,
    Calendar.WEEK_OF_MONTH,
    Calendar.AM_PM,
    Calendar.HOUR,
    Calendar.HOUR,
    Calendar.ZONE_OFFSET,
    Calendar.ZONE_OFFSET,
    WEEK_YEAR, // Pseudo Calendar field
    ISO_DAY_OF_WEEK, // Pseudo Calendar field
    Calendar.ZONE_OFFSET,
    Calendar.MONTH
  )

  // Map index into pattern character string to DateFormat field number
  private val PATTERN_INDEX_TO_DATE_FORMAT_FIELD: Array[Int] = Array(
    DateFormat.ERA_FIELD,
    DateFormat.YEAR_FIELD,
    DateFormat.MONTH_FIELD,
    DateFormat.DATE_FIELD,
    DateFormat.HOUR_OF_DAY1_FIELD,
    DateFormat.HOUR_OF_DAY0_FIELD,
    DateFormat.MINUTE_FIELD,
    DateFormat.SECOND_FIELD,
    DateFormat.MILLISECOND_FIELD,
    DateFormat.DAY_OF_WEEK_FIELD,
    DateFormat.DAY_OF_YEAR_FIELD,
    DateFormat.DAY_OF_WEEK_IN_MONTH_FIELD,
    DateFormat.WEEK_OF_YEAR_FIELD,
    DateFormat.WEEK_OF_MONTH_FIELD,
    DateFormat.AM_PM_FIELD,
    DateFormat.HOUR1_FIELD,
    DateFormat.HOUR0_FIELD,
    DateFormat.TIMEZONE_FIELD,
    DateFormat.TIMEZONE_FIELD,
    DateFormat.YEAR_FIELD,
    DateFormat.DAY_OF_WEEK_FIELD,
    DateFormat.TIMEZONE_FIELD,
    DateFormat.MONTH_FIELD
  )

  // Maps from DecimalFormatSymbols index to Field constant
  private lazy val PATTERN_INDEX_TO_DATE_FORMAT_FIELD_ID: Array[DateFormat.Field] = Array(
    DateFormat.Field.ERA,
    DateFormat.Field.YEAR,
    DateFormat.Field.MONTH,
    DateFormat.Field.DAY_OF_MONTH,
    DateFormat.Field.HOUR_OF_DAY1,
    DateFormat.Field.HOUR_OF_DAY0,
    DateFormat.Field.MINUTE,
    DateFormat.Field.SECOND,
    DateFormat.Field.MILLISECOND,
    DateFormat.Field.DAY_OF_WEEK,
    DateFormat.Field.DAY_OF_YEAR,
    DateFormat.Field.DAY_OF_WEEK_IN_MONTH,
    DateFormat.Field.WEEK_OF_YEAR,
    DateFormat.Field.WEEK_OF_MONTH,
    DateFormat.Field.AM_PM,
    DateFormat.Field.HOUR1,
    DateFormat.Field.HOUR0,
    DateFormat.Field.TIME_ZONE,
    DateFormat.Field.TIME_ZONE,
    DateFormat.Field.YEAR,
    DateFormat.Field.DAY_OF_WEEK,
    DateFormat.Field.TIME_ZONE,
    DateFormat.Field.MONTH
  )

  /** Encodes the given tag and length and puts encoded char(s) into buffer. */
  private def encode(tag: Int, length: Int, buffer: java.lang.StringBuilder): Unit = {
    if (tag == PATTERN_ISO_ZONE && length >= 4)
      throw new IllegalArgumentException("invalid ISO 8601 format: length=" + length)
    if (length < 255) {
      buffer.append((tag << 8 | length).toChar)
    } else {
      buffer.append(((tag << 8) | 0xff).toChar)
      buffer.append((length >>> 16).toChar)
      buffer.append((length & 0xffff).toChar)
    }
  }

  // ------------------------------------------------------------------ CalendarBuilder helpers

  private def toISODayOfWeek(calendarDayOfWeek: Int): Int =
    if (calendarDayOfWeek == Calendar.SUNDAY) 7 else calendarDayOfWeek - 1

  private def toCalendarDayOfWeek(isoDayOfWeek: Int): Int =
    if (!isValidDayOfWeek(isoDayOfWeek)) {
      // adjust later for lenient mode
      isoDayOfWeek
    } else if (isoDayOfWeek == 7) Calendar.SUNDAY
    else isoDayOfWeek + 1

  private def isValidDayOfWeek(dayOfWeek: Int): Boolean = dayOfWeek > 0 && dayOfWeek <= 7

  /** The JDK's `java.text.CalendarBuilder`: keeps parsed field values in parsing order and sets them on a
    * Calendar so that its field resolution sees the most recently parsed fields last.
    */
  private final class CalendarBuilder {
    import CalendarBuilder._

    // stamp[] (lower half) and field[] (upper half) combined
    private val field = new Array[Int](MAX_FIELD * 2)
    private var nextStamp = MINIMUM_USER_STAMP
    private var maxFieldIndex = -1

    def set(index0: Int, value0: Int): CalendarBuilder = {
      var index = index0
      var value = value0
      if (index == ISO_DAY_OF_WEEK) {
        index = Calendar.DAY_OF_WEEK
        value = toCalendarDayOfWeek(value)
      }
      field(index) = nextStamp
      nextStamp += 1
      field(MAX_FIELD + index) = value
      if (index > maxFieldIndex && index < Calendar.FIELD_COUNT) maxFieldIndex = index
      this
    }

    def addYear(value: Int): CalendarBuilder = {
      field(MAX_FIELD + Calendar.YEAR) += value
      field(MAX_FIELD + WEEK_YEAR) += value
      this
    }

    def isSet(index0: Int): Boolean = {
      val index = if (index0 == ISO_DAY_OF_WEEK) Calendar.DAY_OF_WEEK else index0
      field(index) > UNSET
    }

    def clear(index0: Int): CalendarBuilder = {
      val index = if (index0 == ISO_DAY_OF_WEEK) Calendar.DAY_OF_WEEK else index0
      field(index) = UNSET
      field(MAX_FIELD + index) = 0
      this
    }

    def establish(cal: Calendar): Calendar = {
      var weekDate = isSet(WEEK_YEAR) && field(WEEK_YEAR) > field(Calendar.YEAR)
      if (weekDate && !cal.isWeekDateSupported()) {
        // Use YEAR instead
        if (!isSet(Calendar.YEAR)) set(Calendar.YEAR, field(MAX_FIELD + WEEK_YEAR))
        weekDate = false
      }

      cal.clear()
      // Set the fields from the min stamp to the max stamp so that the field resolution works in the
      // Calendar.
      var stamp = MINIMUM_USER_STAMP
      while (stamp < nextStamp) {
        var index = 0
        var found = false
        while (!found && index <= maxFieldIndex) {
          if (field(index) == stamp) {
            cal.set(index, field(MAX_FIELD + index))
            found = true
          }
          index += 1
        }
        stamp += 1
      }

      if (weekDate) {
        var weekOfYear = if (isSet(Calendar.WEEK_OF_YEAR)) field(MAX_FIELD + Calendar.WEEK_OF_YEAR) else 1
        var dayOfWeek =
          if (isSet(Calendar.DAY_OF_WEEK)) field(MAX_FIELD + Calendar.DAY_OF_WEEK) else cal.getFirstDayOfWeek()
        if (!isValidDayOfWeek(dayOfWeek) && cal.isLenient()) {
          if (dayOfWeek >= 8) {
            dayOfWeek -= 1
            weekOfYear += dayOfWeek / 7
            dayOfWeek = (dayOfWeek % 7) + 1
          } else {
            while (dayOfWeek <= 0) {
              dayOfWeek += 7
              weekOfYear -= 1
            }
          }
          dayOfWeek = toCalendarDayOfWeek(dayOfWeek)
        }
        cal.setWeekDate(field(MAX_FIELD + WEEK_YEAR), weekOfYear, dayOfWeek)
      }
      cal
    }

    override def toString(): String = {
      val sj = new java.util.StringJoiner(",", "CalendarBuilder:[", "]")
      var i = 0
      while (i < MAX_FIELD) {
        if (isSet(i)) sj.add(s"$i=${field(i)}:${field(MAX_FIELD + i)}")
        i += 1
      }
      sj.toString()
    }
  }

  private object CalendarBuilder {
    private final val UNSET = 0
    private final val MINIMUM_USER_STAMP = 2
    private final val MAX_FIELD = Calendar.FIELD_COUNT + 1
  }

  // ------------------------------------------------------------------ FieldPosition delegates

  private type FieldDelegate = Format.FieldDelegate

  /** The delegate of `DontCareFieldPosition`: ignores every field. */
  private object NoFieldDelegate extends Format.FieldDelegate {
    def formatted(attr: Format.Field, value: AnyRef, start: Int, end: Int, buffer: StringBuffer): Unit = ()
    def formatted(fieldID: Int, attr: Format.Field, value: AnyRef, start: Int, end: Int, buffer: StringBuffer): Unit =
      ()
  }

  /** The JDK's `FieldPosition.Delegate`: records the first non-empty occurrence of the requested field. */
  private final class FieldPositionDelegate(pos: FieldPosition) extends Format.FieldDelegate {

    /** Indicates whether the field has been encountered before. */
    private var encounteredField = false

    def formatted(attr: Format.Field, value: AnyRef, start: Int, end: Int, buffer: StringBuffer): Unit =
      if (!encounteredField && matchesField(attr)) {
        pos.setBeginIndex(start)
        pos.setEndIndex(end)
        encounteredField = start != end
      }

    def formatted(fieldID: Int, attr: Format.Field, value: AnyRef, start: Int, end: Int, buffer: StringBuffer): Unit =
      if (!encounteredField && matchesField(attr, fieldID)) {
        pos.setBeginIndex(start)
        pos.setEndIndex(end)
        encounteredField = start != end
      }

    private def matchesField(attr: Format.Field): Boolean =
      if (pos.getFieldAttribute() != null) pos.getFieldAttribute().equals(attr) else false

    private def matchesField(attr: Format.Field, field: Int): Boolean =
      if (pos.getFieldAttribute() != null) pos.getFieldAttribute().equals(attr)
      else field == pos.getField()
  }

  // ------------------------------------------------------------------ numbers

  /** The JDK's `CalendarUtils.sprintf0d`: `value` zero-padded to `width` characters (the sign included). */
  private def sprintf0d(sb: StringBuffer, value: Int, width0: Int): StringBuffer = {
    var d = value.toLong
    var width = width0
    if (d < 0) {
      sb.append('-')
      d = -d
      width -= 1
    }
    var n = 10
    var i = 2
    while (i < width) {
      n *= 10
      i += 1
    }
    i = 1
    while (i < width && d < n) {
      sb.append('0')
      n /= 10
      i += 1
    }
    sb.append(d)
    sb
  }

  /** What the JDK's integer `DecimalFormat` (no grouping) appends for `value` with the given minimum and
    * maximum integer digits: the least significant `maxDigits` digits, zero-padded to `minDigits`, with a
    * leading '-' for negative values.
    */
  private def formatInteger(value: Long, minDigits: Int, maxDigits: Int, buffer: StringBuffer): Unit = {
    var digits = if (value < 0) java.lang.Long.toString(value).substring(1) else java.lang.Long.toString(value)
    if (digits.length() > maxDigits) digits = digits.substring(digits.length() - maxDigits)
    if (value < 0) buffer.append('-')
    var pad = minDigits - digits.length()
    while (pad > 0) {
      buffer.append('0')
      pad -= 1
    }
    buffer.append(digits)
  }

  /** What the JDK's integer `DecimalFormat` (no grouping, parse-integer-only) parses at `pos`: an optional
    * '-', decimal digits and an optional exponent ("E", an optional '-', digits). Returns a `Long` when the
    * value is an integer that fits, a `Double` otherwise, and null (setting the error index) when no digit is
    * found.
    */
  private def parseNumber(text: String, pos: ParsePosition): Number = {
    val length = text.length()
    val oldStart = pos.getIndex()
    var position = oldStart
    val negative = position < length && text.charAt(position) == '-'
    if (negative) position += 1

    val digits = new java.lang.StringBuilder()
    var scanning = true
    while (scanning && position < length) {
      val digit = Character.digit(text.charAt(position), 10)
      if (digit >= 0) {
        digits.append(('0' + digit).toChar)
        position += 1
      } else scanning = false
    }
    if (digits.length() == 0) {
      pos.setIndex(oldStart)
      pos.setErrorIndex(oldStart)
      return null
    }

    var exponent = 0L
    var sawExponent = false
    if (position < length && text.charAt(position) == 'E') {
      var p = position + 1
      val expNegative = p < length && text.charAt(p) == '-'
      if (expNegative) p += 1
      val expStart = p
      var exp = 0L
      var expScanning = true
      while (expScanning && p < length) {
        val digit = Character.digit(text.charAt(p), 10)
        if (digit >= 0) {
          if (exp < Int.MaxValue) exp = exp * 10 + digit
          p += 1
        } else expScanning = false
      }
      if (p > expStart) {
        position = p
        exponent = if (expNegative) -exp else exp
        sawExponent = true
      }
    }
    pos.setIndex(position)

    if (!sawExponent && digits.length() <= 18) {
      val v = java.lang.Long.parseLong(digits.toString())
      if (negative && v == 0L) java.lang.Double.valueOf(-0.0)
      else java.lang.Long.valueOf(if (negative) -v else v)
    } else {
      var bd = new java.math.BigDecimal(digits.toString())
      if (sawExponent) bd = bd.scaleByPowerOfTen(Math.max(Math.min(exponent, 100000L), -100000L).toInt)
      if (negative) bd = bd.negate()
      val isInteger = bd.signum() == 0 || bd.stripTrailingZeros().scale() <= 0
      if (isInteger && bd.signum() != 0 && bd.compareTo(LongMin) >= 0 && bd.compareTo(LongMax) <= 0)
        java.lang.Long.valueOf(bd.longValue())
      else if (isInteger && bd.signum() == 0)
        if (negative) java.lang.Double.valueOf(-0.0) else java.lang.Long.valueOf(0L)
      else java.lang.Double.valueOf(bd.doubleValue())
    }
  }

  private val LongMin = java.math.BigDecimal.valueOf(Long.MinValue)
  private val LongMax = java.math.BigDecimal.valueOf(Long.MaxValue)

  // ------------------------------------------------------------------ locale data

  private val EnglishEras = Array("BC", "AD")
  private val EnglishMonths = Array(
    "January",
    "February",
    "March",
    "April",
    "May",
    "June",
    "July",
    "August",
    "September",
    "October",
    "November",
    "December",
    ""
  )
  private val EnglishShortMonths =
    Array("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec", "")
  private val EnglishWeekdays = Array("", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
  private val EnglishShortWeekdays = Array("", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
  private val EnglishAmPm = Array("AM", "PM")

  private def lacks(names: Array[String], size: Int): Boolean =
    names == null || names.length < size || names.forall(n => n == null || n.isEmpty())

  /** The locale's `DateFormatSymbols`, with the JDK's English names where scala-java-locales has none.
    * English and the empty locale (see [[DateFormat.isEnglish]]) always get the JDK's English names:
    * scala-java-locales serves its root data (eras "BCE"/"CE", months "M01"...) for them.
    */
  private def symbolsFor(locale: Locale): DateFormatSymbols = {
    val dfs = DateFormatSymbols.getInstance(locale)
    if (DateFormat.isEnglish(locale)) {
      dfs.setEras(EnglishEras)
      dfs.setMonths(EnglishMonths)
      dfs.setShortMonths(EnglishShortMonths)
      dfs.setWeekdays(EnglishWeekdays)
      dfs.setShortWeekdays(EnglishShortWeekdays)
      dfs.setAmPmStrings(EnglishAmPm)
    }
    if (lacks(dfs.getEras(), 2)) dfs.setEras(EnglishEras)
    if (lacks(dfs.getMonths(), 12)) dfs.setMonths(EnglishMonths)
    if (lacks(dfs.getShortMonths(), 12)) dfs.setShortMonths(EnglishShortMonths)
    if (lacks(dfs.getWeekdays(), 8)) dfs.setWeekdays(EnglishWeekdays)
    if (lacks(dfs.getShortWeekdays(), 8)) dfs.setShortWeekdays(EnglishShortWeekdays)
    if (lacks(dfs.getAmPmStrings(), 2)) dfs.setAmPmStrings(EnglishAmPm)
    dfs
  }

  /** The JDK's English (CLDR) names of common zones: ID, long standard, short standard, long daylight, short
    * daylight (the layout of `DateFormatSymbols.getZoneStrings`).
    */
  private val KnownZoneNames: Array[Array[String]] = {
    def zones(ids: Seq[String], names: String*): Seq[Array[String]] = ids.map(id => (id +: names).toArray)
    val utc = Seq("Coordinated Universal Time", "UTC", "Coordinated Universal Time", "UTC")
    val gmt = Seq("Greenwich Mean Time", "GMT", "Greenwich Mean Time", "GMT")
    val pacific = Seq("Pacific Standard Time", "PST", "Pacific Daylight Time", "PDT")
    val mountain = Seq("Mountain Standard Time", "MST", "Mountain Daylight Time", "MDT")
    val central = Seq("Central Standard Time", "CST", "Central Daylight Time", "CDT")
    val eastern = Seq("Eastern Standard Time", "EST", "Eastern Daylight Time", "EDT")
    val alaska = Seq("Alaska Standard Time", "AKST", "Alaska Daylight Time", "AKDT")
    val hawaii = Seq("Hawaii-Aleutian Standard Time", "HST", "Hawaii-Aleutian Daylight Time", "HDT")
    val cet = Seq("Central European Standard Time", "CET", "Central European Summer Time", "CEST")
    val eet = Seq("Eastern European Standard Time", "EET", "Eastern European Summer Time", "EEST")
    val wet = Seq("Western European Standard Time", "WET", "Western European Summer Time", "WEST")
    val japan = Seq("Japan Standard Time", "JST", "Japan Daylight Time", "JDT")
    val aeast = Seq("Australian Eastern Standard Time", "AEST", "Australian Eastern Daylight Time", "AEDT")
    (zones(Seq("UTC", "Etc/UTC", "Etc/UCT", "UCT", "Etc/Universal", "Universal", "Etc/Zulu", "Zulu"), utc*) ++
      zones(Seq("GMT", "Etc/GMT", "Etc/GMT0", "Etc/GMT+0", "Etc/GMT-0", "Etc/Greenwich", "Greenwich"), gmt*) ++
      zones(Seq("America/Los_Angeles", "US/Pacific", "PST", "America/Tijuana", "America/Vancouver"), pacific*) ++
      zones(Seq("America/Denver", "US/Mountain", "America/Phoenix", "US/Arizona", "America/Edmonton"), mountain*) ++
      zones(Seq("America/Chicago", "US/Central", "CST", "America/Winnipeg"), central*) ++
      zones(Seq("America/New_York", "US/Eastern", "America/Detroit", "America/Toronto"), eastern*) ++
      zones(Seq("America/Anchorage", "US/Alaska", "AST"), alaska*) ++
      zones(Seq("Pacific/Honolulu", "US/Hawaii"), hawaii*) ++
      Seq(
        Array("Europe/London", "Greenwich Mean Time", "GMT", "British Summer Time", "BST"),
        Array("Europe/Dublin", "Greenwich Mean Time", "GMT", "Irish Standard Time", "IST")
      ) ++
      zones(
        Seq(
          "Europe/Paris",
          "Europe/Berlin",
          "Europe/Warsaw",
          "Europe/Amsterdam",
          "Europe/Brussels",
          "Europe/Vienna",
          "Europe/Prague",
          "Europe/Budapest",
          "Europe/Rome",
          "Europe/Madrid",
          "Europe/Stockholm",
          "Europe/Oslo",
          "Europe/Copenhagen",
          "Europe/Zurich",
          "Europe/Belgrade",
          "Europe/Bratislava",
          "Europe/Ljubljana",
          "Europe/Zagreb",
          "Europe/Luxembourg",
          "Europe/Monaco",
          "Europe/Malta",
          "Europe/Andorra",
          "Poland",
          "CET"
        ),
        cet*
      ) ++
      zones(
        Seq(
          "Europe/Helsinki",
          "Europe/Athens",
          "Europe/Bucharest",
          "Europe/Sofia",
          "Europe/Riga",
          "Europe/Vilnius",
          "Europe/Tallinn",
          "Europe/Kiev",
          "Europe/Kyiv",
          "EET"
        ),
        eet*
      ) ++
      zones(Seq("Europe/Lisbon", "Portugal", "Atlantic/Canary", "Atlantic/Madeira", "WET"), wet*) ++
      zones(Seq("Asia/Tokyo", "Japan", "JST"), japan*) ++
      zones(Seq("Australia/Sydney", "Australia/Melbourne", "Australia/Canberra", "Australia/Hobart"), aeast*)).toArray
  }

  private def getZoneIndex(id: String, zoneStrings: Array[Array[String]]): Int = {
    var index = 0
    while (index < zoneStrings.length) {
      if (id.equals(zoneStrings(index)(0))) return index
      index += 1
    }
    -1
  }

  /** The JDK's `TimeZone.getDisplayName(daylight, style, locale)`: the name from the locale data, a custom
    * ID itself, else "GMT+hh:mm" for the zone's raw offset (plus its DST savings for the daylight name).
    */
  private def zoneDisplayName(tz: TimeZone, daylight: Boolean, style: Int, locale: Locale): String = {
    val name = tz.getDisplayName(daylight, style, locale)
    if (name != null) name
    else {
      val id = tz.getID()
      val index = getZoneIndex(id, KnownZoneNames)
      if (index != -1) {
        KnownZoneNames(index)((if (daylight) 3 else 1) + (if (style == TimeZone.SHORT) 1 else 0))
      } else if (id.startsWith("GMT") && id.length() > 3 && (id.charAt(3) == '+' || id.charAt(3) == '-')) {
        id
      } else {
        var offset = tz.getRawOffset()
        if (daylight) offset += tz.getDSTSavings()
        toCustomID(offset)
      }
    }
  }

  /** The JDK's `ZoneInfoFile.toCustomID`: "GMT+hh:mm" for an offset in milliseconds. */
  private def toCustomID(gmtOffset: Int): String = {
    var offset = gmtOffset / 60000
    val sign =
      if (offset >= 0) '+'
      else {
        offset = -offset
        '-'
      }
    val hh = offset / 60
    val mm = offset % 60

    val buf = Array('G', 'M', 'T', sign, '0', '0', ':', '0', '0')
    if (hh >= 10) buf(4) = (buf(4) + hh / 10).toChar
    buf(5) = (buf(5) + hh % 10).toChar
    if (mm != 0) {
      buf(7) = (buf(7) + mm / 10).toChar
      buf(8) = (buf(8) + mm % 10).toChar
    }
    new String(buf)
  }
}
