/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

import java.io.{ByteArrayInputStream, ByteArrayOutputStream}
import java.nio.charset.StandardCharsets
import java.time.{Instant, ZoneId, ZonedDateTime}
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Supplier
import java.util.logging.{
  ConsoleHandler,
  ErrorManager,
  Filter,
  Formatter,
  Handler,
  Level,
  LogManager,
  LogRecord,
  Logger,
  SimpleFormatter,
  StreamHandler
}

/** The java.util.logging shim must behave like the JDK where pgjdbc relies on
  * it.
  */
class LoggingShimTest extends munit.FunSuite {

  private val nl = System.lineSeparator()

  /** A parameter that counts how often it is rendered. */
  final class Counting(var n: Int = 0) {
    override def toString(): String = { n += 1; "counted" }
  }

  private def capture(
      logger: Logger,
      level: Level = Level.ALL,
      formatter: Formatter = new SimpleFormatter()
  ): (StreamHandler, ByteArrayOutputStream) = {
    val out = new ByteArrayOutputStream()
    val h = new StreamHandler(out, formatter)
    h.setLevel(level)
    logger.addHandler(h)
    logger.setUseParentHandlers(false)
    (h, out)
  }

  private def text(h: Handler, out: ByteArrayOutputStream): String = {
    h.flush()
    new String(out.toByteArray(), StandardCharsets.UTF_8)
  }

  private val messageOnly = new Formatter {
    override def format(record: LogRecord): String =
      record.getLevel().getName() + ":" + formatMessage(record) + "\n"
  }

  test("hierarchy, caching and parent re-linking") {
    val c = Logger.getLogger("shim.h1.b.c")
    assert(Logger.getLogger("shim.h1.b.c") eq c)
    val root = Logger.getLogger("")
    assertEquals(root.getName(), "")
    assertEquals(root.getParent(), null)
    assert(LogManager.getLogManager().getLogger("") eq root)
    // no intermediate loggers exist yet: parent is the root
    assert(c.getParent() eq root)
    // creating an intermediate logger re-parents the existing child
    val b = Logger.getLogger("shim.h1.b")
    assert(c.getParent() eq b)
    assert(b.getParent() eq root)
    val top = Logger.getLogger("shim.h1")
    assert(b.getParent() eq top)
    assert(c.getParent() eq b)
    assert(top.getParent() eq root)
    assert(LogManager.getLogManager().getLogger("shim.h1.b") eq b)
    assertEquals(LogManager.getLogManager().getLogger("shim.h1.nope"), null)
    // "shim.h1.bb" is not a child of "shim.h1.b"
    val bb = Logger.getLogger("shim.h1.bb")
    assert(bb.getParent() eq top)
    var names = Set.empty[String]
    val en = LogManager.getLogManager().getLoggerNames()
    while (en.hasMoreElements()) names += en.nextElement()
    assert(Set("", "global", "shim.h1", "shim.h1.b", "shim.h1.b.c").subsetOf(names))
    assert(Logger.getGlobal().getParent() eq root)
    assertEquals(Logger.getGlobal().getName(), Logger.GLOBAL_LOGGER_NAME)
    intercept[NullPointerException](Logger.getLogger(null))
  }

  test("effective level is inherited and propagated") {
    val root = Logger.getLogger("")
    assertEquals(root.getLevel(), Level.INFO)
    val c = Logger.getLogger("shim.lv.x.y")
    assertEquals(c.getLevel(), null)
    assert(c.isLoggable(Level.INFO))
    assert(!c.isLoggable(Level.FINE))

    val x = Logger.getLogger("shim.lv.x")
    x.setLevel(Level.FINE)
    assert(c.isLoggable(Level.FINE))
    assert(!c.isLoggable(Level.FINER))
    assertEquals(c.getLevel(), null)

    // a level set above an intermediate logger reaches the grandchild
    val lv = Logger.getLogger("shim.lv")
    lv.setLevel(Level.FINEST)
    assert(!c.isLoggable(Level.FINER)) // x still FINE
    x.setLevel(null)
    assert(c.isLoggable(Level.FINEST))

    c.setLevel(Level.OFF)
    assert(!c.isLoggable(Level.SEVERE))
    assert(!c.isLoggable(Level.OFF))
    c.setLevel(Level.ALL)
    assert(c.isLoggable(Level.FINEST))
    c.setLevel(null)
    lv.setLevel(null)
    assert(!c.isLoggable(Level.FINE))
    assert(c.isLoggable(Level.INFO))
  }

  test("root logger has a ConsoleHandler at INFO with a SimpleFormatter") {
    val hs = Logger.getLogger("").getHandlers()
    assertEquals(hs.length, 1)
    val h = hs(0)
    assert(h.isInstanceOf[ConsoleHandler])
    assertEquals(h.getLevel(), Level.INFO)
    assert(h.getFormatter().isInstanceOf[SimpleFormatter])
    assertEquals(
      LogManager.getLogManager().getProperty("java.util.logging.ConsoleHandler.level"),
      "INFO"
    )
  }

  test("records propagate to parent handlers unless useParentHandlers is off") {
    val parent = Logger.getLogger("shim.prop")
    val child = Logger.getLogger("shim.prop.child")
    val (ph, pout) = capture(parent, formatter = messageOnly)
    val out = new ByteArrayOutputStream()
    val ch = new StreamHandler(out, messageOnly)
    child.addHandler(ch)
    assertEquals(child.getHandlers().toList, List(ch))
    child.warning("one")
    assertEquals(text(ch, out), "WARNING:one\n")
    assertEquals(text(ph, pout), "WARNING:one\n")
    child.setUseParentHandlers(false)
    assert(!child.getUseParentHandlers())
    child.warning("two")
    assertEquals(text(ch, out), "WARNING:one\nWARNING:two\n")
    assertEquals(text(ph, pout), "WARNING:one\n")
    child.removeHandler(ch)
    child.removeHandler(null)
    assertEquals(child.getHandlers().length, 0)
    intercept[NullPointerException](child.addHandler(null))
  }

  test("StreamHandler writes SimpleFormatter output in the JDK default format") {
    val log = Logger.getLogger("shim.out")
    val (h, out) = capture(log)
    log.log(Level.INFO, "hello {0} and {1}", Array[AnyRef]("x", "y"))
    val s = text(h, out)
    val pattern =
      ("""[A-Z][a-z]{2} \d{2}, \d{4} \d{1,2}:\d{2}:\d{2} [AP]M (\S+)(?: (\S+))?""" +
        java.util.regex.Pattern.quote(nl) + "INFO: hello x and y" +
        java.util.regex.Pattern.quote(nl)).r
    s match {
      case pattern(cls, _) =>
        assert(!cls.startsWith("java.util.logging"), s)
      case _ => fail("unexpected output: " + s)
    }
  }

  test("SimpleFormatter source, logger name, level and thrown") {
    System.setProperty(
      "java.util.logging.SimpleFormatter.format",
      "%4$s|%3$s|%2$s|%5$s%6$s%n"
    )
    val f =
      try new SimpleFormatter()
      finally System.clearProperty("java.util.logging.SimpleFormatter.format")
    val r = new LogRecord(Level.WARNING, "m {0}")
    r.setLoggerName("lg")
    r.setParameters(Array[AnyRef](Integer.valueOf(7)))
    r.setSourceClassName("Cls")
    r.setSourceMethodName("meth")
    assertEquals(f.format(r), "WARNING|lg|Cls meth|m 7" + nl)
    r.setSourceMethodName(null)
    assertEquals(f.format(r), "WARNING|lg|Cls|m 7" + nl)
    r.setSourceClassName(null)
    assertEquals(f.format(r), "WARNING|lg|lg|m 7" + nl)
    r.setThrown(new RuntimeException("boom"))
    val withThrown = f.format(r)
    assert(withThrown.startsWith("WARNING|lg|lg|m 7" + nl + "java.lang.RuntimeException: boom"), withThrown)
  }

  test("SimpleFormatter date/time conversions") {
    System.setProperty(
      "java.util.logging.SimpleFormatter.format",
      "%1$tY-%1$tm-%1$td %1$tH:%1$tM:%1$tS.%1$tL %1$tB %1$ta %1$tp %1$Tp|%1$tF %1$tT%n"
    )
    val f =
      try new SimpleFormatter()
      finally System.clearProperty("java.util.logging.SimpleFormatter.format")
    val r = new LogRecord(Level.INFO, "")
    val inst = Instant.parse("2021-03-04T05:06:07.089Z")
    r.setInstant(inst)
    val z = ZonedDateTime.ofInstant(inst, ZoneId.systemDefault())
    def p2(i: Int) = f"$i%02d"
    val months = Array("January", "February", "March", "April", "May", "June", "July",
      "August", "September", "October", "November", "December")
    val days = Array("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val ampm = if (z.getHour() < 12) "am" else "pm"
    val date = s"${z.getYear()}-${p2(z.getMonthValue())}-${p2(z.getDayOfMonth())}"
    val time = s"${p2(z.getHour())}:${p2(z.getMinute())}:${p2(z.getSecond())}"
    assertEquals(
      f.format(r),
      s"$date $time.089 ${months(z.getMonthValue() - 1)} ${days(z.getDayOfWeek().getValue() - 1)} $ampm ${ampm.toUpperCase()}|$date $time" + nl
    )
  }

  test("invalid SimpleFormatter.format falls back to the default") {
    System.setProperty("java.util.logging.SimpleFormatter.format", "%9$s %q")
    val f =
      try new SimpleFormatter()
      finally System.clearProperty("java.util.logging.SimpleFormatter.format")
    val r = new LogRecord(Level.SEVERE, "msg")
    r.setLoggerName("L")
    assert(f.format(r).endsWith(nl + "SEVERE: msg" + nl), f.format(r))
  }

  test("formatMessage substitutes only when the message has {digit") {
    val f = new SimpleFormatter()
    val r = new LogRecord(Level.INFO, "a {0} b {1} c")
    assertEquals(f.formatMessage(r), "a {0} b {1} c") // no params
    r.setParameters(Array[AnyRef]())
    assertEquals(f.formatMessage(r), "a {0} b {1} c") // empty params
    r.setParameters(Array[AnyRef]("X", null))
    assertEquals(f.formatMessage(r), "a X b null c")
    // no "{<digit>": returned unchanged even with params, quotes kept
    r.setMessage("it's {x} {")
    assertEquals(f.formatMessage(r), "it's {x} {")
    // with "{<digit>" MessageFormat quoting applies
    r.setMessage("it''s {0}")
    assertEquals(f.formatMessage(r), "it's X")
    r.setMessage(null)
    assertEquals(f.formatMessage(r), null)
  }

  test("Level.parse, equality and names") {
    assert(Level.parse("FINE") eq Level.FINE)
    assert(Level.parse("500") eq Level.FINE)
    assert(Level.parse("OFF") eq Level.OFF)
    assert(Level.parse(Int.MinValue.toString) eq Level.ALL)
    val custom = Level.parse("1234")
    assertEquals(custom.intValue(), 1234)
    assertEquals(custom.getName(), "1234")
    assert(Level.parse("1234") eq custom) // now known
    intercept[IllegalArgumentException](Level.parse("fine"))
    intercept[IllegalArgumentException](Level.parse("NOPE"))
    intercept[NullPointerException](Level.parse(null))
    assertEquals(
      List(Level.OFF, Level.SEVERE, Level.WARNING, Level.INFO, Level.CONFIG, Level.FINE,
        Level.FINER, Level.FINEST, Level.ALL).map(_.intValue()),
      List(Int.MaxValue, 1000, 900, 800, 700, 500, 400, 300, Int.MinValue)
    )
    class MyLevel(n: String, v: Int) extends Level(n, v)
    val mine = new MyLevel("MINE_FINE", 500)
    assertEquals[Any, Any](mine, Level.FINE) // equality is by intValue
    assertEquals(mine.hashCode(), 500)
    assert(Level.parse("MINE_FINE") eq mine)
    assertEquals(Level.INFO.toString(), "INFO")
    assertEquals(Level.INFO.getLocalizedName(), "INFO")
    assertEquals(Level.INFO.getResourceBundleName(), "sun.util.logging.resources.logging")
  }

  test("disabled levels neither format nor evaluate suppliers") {
    val log = Logger.getLogger("shim.disabled")
    val (h, out) = capture(log, level = Level.INFO)
    log.setLevel(Level.INFO)
    val p = new Counting()
    val calls = new AtomicInteger()
    val sup: Supplier[String] = () => { calls.incrementAndGet(); "s" }
    log.log(Level.FINE, "x {0}", p)
    log.fine(sup)
    log.logp(Level.FINEST, "C", "m", "x {0}", p)
    assertEquals(p.n, 0)
    assertEquals(calls.get(), 0)
    // logger lets it through but the handler level rejects it: still not
    // formatted
    log.setLevel(Level.ALL)
    log.log(Level.FINE, "x {0}", p)
    assertEquals(p.n, 0)
    assertEquals(text(h, out), "")
    log.log(Level.INFO, "x {0}", p)
    log.info(sup)
    assertEquals(p.n, 1)
    assertEquals(calls.get(), 1)
  }

  test("logger and handler filters") {
    val log = Logger.getLogger("shim.filter")
    val (h, out) = capture(log, formatter = messageOnly)
    log.setFilter((r: LogRecord) => !r.getMessage().startsWith("drop"))
    log.info("drop me")
    log.info("keep")
    h.setFilter((r: LogRecord) => r.getMessage() != "keep2")
    log.info("keep2")
    log.info("keep3")
    assertEquals(text(h, out), "INFO:keep\nINFO:keep3\n")
    assert(log.getFilter() != null)
    h.setFilter(null)
    assertEquals(h.getFilter(), null)
  }

  test("entering / exiting / throwing / logp") {
    val log = Logger.getLogger("shim.entry")
    val records = new java.util.ArrayList[LogRecord]()
    val h = new Handler {
      override def publish(record: LogRecord): Unit = records.add(record)
      override def flush(): Unit = ()
      override def close(): Unit = ()
    }
    log.addHandler(h)
    log.setUseParentHandlers(false)
    log.setLevel(Level.FINER)
    log.entering("C", "m")
    log.entering("C", "m", "p")
    log.entering("C", "m", Array[AnyRef]("a", "b"))
    log.exiting("C", "m")
    log.exiting("C", "m", "r")
    val ex = new RuntimeException()
    log.throwing("C", "m", ex)
    val msgs = (0 until records.size()).map(i => records.get(i).getMessage()).toList
    assertEquals(msgs, List("ENTRY", "ENTRY {0}", "ENTRY {0} {1}", "RETURN", "RETURN {0}", "THROW"))
    (0 until records.size()).foreach { i =>
      val r = records.get(i)
      assertEquals(r.getLevel(), Level.FINER)
      assertEquals(r.getSourceClassName(), "C")
      assertEquals(r.getSourceMethodName(), "m")
      assertEquals(r.getLoggerName(), "shim.entry")
    }
    assert(records.get(5).getThrown() eq ex)
    log.setLevel(Level.FINE)
    log.entering("C", "m")
    assertEquals(records.size(), 6)
  }

  test("LogRecord fields") {
    val before = Instant.now()
    val r1 = new LogRecord(Level.INFO, "a")
    val r2 = new LogRecord(Level.INFO, "b")
    assert(r2.getSequenceNumber() > r1.getSequenceNumber())
    assert(!r1.getInstant().isBefore(before))
    assertEquals(r1.getMillis(), r1.getInstant().toEpochMilli())
    r1.setMillis(1234L)
    assertEquals(r1.getInstant(), Instant.ofEpochMilli(1234L))
    assertEquals(r1.getLongThreadID(), Thread.currentThread().getId())
    assertEquals(r1.getParameters(), null)
    assertEquals(r1.getThrown(), null)
    assertEquals(r1.getLoggerName(), null)
    intercept[NullPointerException](new LogRecord(null, "x"))
    intercept[NullPointerException](r1.setLevel(null))
    r1.setSourceClassName(null)
    assertEquals(r1.getSourceClassName(), null) // explicitly set: no inference
  }

  test("caller inference names the logging call site") {
    val log = Logger.getLogger("shim.caller")
    var cls: String = "<unset>"
    val h = new Handler {
      override def publish(record: LogRecord): Unit =
        cls = record.getSourceClassName()
      override def flush(): Unit = ()
      override def close(): Unit = ()
    }
    log.addHandler(h)
    log.setUseParentHandlers(false)
    log.info("where am I")
    assert(cls == null || !cls.startsWith("java.util.logging."), cls)
  }

  test("ErrorManager receives formatter failures") {
    val log = Logger.getLogger("shim.err")
    val bad = new Formatter {
      override def format(record: LogRecord): String =
        throw new IllegalStateException("bad formatter")
    }
    val (h, out) = capture(log, formatter = bad)
    val codes = new java.util.ArrayList[Integer]()
    h.setErrorManager(new ErrorManager {
      override def error(msg: String, ex: Exception, code: Int): Unit =
        codes.add(code)
    })
    log.info("x")
    log.info("y")
    assertEquals(codes.size(), 2)
    assertEquals(codes.get(0).intValue(), ErrorManager.FORMAT_FAILURE)
    assertEquals(text(h, out), "")
    intercept[NullPointerException](h.setErrorManager(null))
    intercept[NullPointerException](h.setFormatter(null))
    intercept[NullPointerException](h.setLevel(null))
  }

  test("StreamHandler head/tail, close and encoding") {
    val f = new Formatter {
      override def format(record: LogRecord): String = "[" + record.getMessage() + "]"
      override def getHead(h: Handler): String = "HEAD"
      override def getTail(h: Handler): String = "TAIL"
    }
    val out = new ByteArrayOutputStream()
    val h = new StreamHandler(out, f)
    assertEquals(h.getLevel(), Level.INFO)
    h.setEncoding("UTF-8")
    assertEquals(h.getEncoding(), "UTF-8")
    intercept[java.io.UnsupportedEncodingException](h.setEncoding("no-such-charset"))
    h.publish(new LogRecord(Level.INFO, "żółw"))
    h.publish(new LogRecord(Level.FINE, "dropped"))
    h.flush()
    assertEquals(new String(out.toByteArray(), StandardCharsets.UTF_8), "HEAD[żółw]")
    h.close()
    assertEquals(new String(out.toByteArray(), StandardCharsets.UTF_8), "HEAD[żółw]TAIL")
    // after close nothing is loggable
    assert(!h.isLoggable(new LogRecord(Level.SEVERE, "x")))
    h.publish(new LogRecord(Level.SEVERE, "x"))
    assertEquals(new String(out.toByteArray(), StandardCharsets.UTF_8), "HEAD[żółw]TAIL")
    // a handler that never logged still writes head + tail on close
    val out2 = new ByteArrayOutputStream()
    val h2 = new StreamHandler(out2, f)
    h2.close()
    assertEquals(new String(out2.toByteArray(), StandardCharsets.UTF_8), "HEADTAIL")
    // no-arg StreamHandler has no output stream
    assert(!new StreamHandler().isLoggable(new LogRecord(Level.SEVERE, "x")))
  }

  test("Handler.isLoggable honours level OFF and null records") {
    val h = new Handler {
      override def publish(record: LogRecord): Unit = ()
      override def flush(): Unit = ()
      override def close(): Unit = ()
    }
    assertEquals(h.getLevel(), Level.ALL)
    assertEquals(h.getFormatter(), null)
    assert(h.isLoggable(new LogRecord(Level.FINEST, "x")))
    assert(!h.isLoggable(null))
    h.setLevel(Level.OFF)
    assert(!h.isLoggable(new LogRecord(Level.OFF, "x")))
  }

  test("anonymous loggers and resource bundles") {
    val anon = Logger.getAnonymousLogger()
    assertEquals(anon.getName(), null)
    assert(anon.getParent() eq Logger.getLogger(""))
    // no resource bundles can be loaded on Scala Native: the JDK's
    // MissingResourceException for a missing bundle
    intercept[java.util.MissingResourceException](
      Logger.getLogger("shim.rb", "no.such.Bundle")
    )
    assertEquals(Logger.getLogger("shim.rb2", null).getResourceBundleName(), null)
  }

  test("readConfiguration applies levels, including to ancestors defined only in config") {
    val mgr = LogManager.getLogManager()
    val existing = Logger.getLogger("shim.cfg.existing")
    val cfg =
      """handlers= java.util.logging.ConsoleHandler
        |.level= INFO
        |java.util.logging.ConsoleHandler.level = INFO
        |java.util.logging.ConsoleHandler.formatter = java.util.logging.SimpleFormatter
        |shim.cfg.existing.level = FINE
        |shim.cfg2.level = FINER
        |shim.cfg3.useParentHandlers = false
        |""".stripMargin
    val listened = new AtomicInteger()
    val listener: Runnable = () => { listened.incrementAndGet(); () }
    mgr.addConfigurationListener(listener)
    try {
      mgr.readConfiguration(new ByteArrayInputStream(cfg.getBytes(StandardCharsets.UTF_8)))
      assertEquals(listened.get(), 1)
      assertEquals(existing.getLevel(), Level.FINE)
      // "shim.cfg2" is created on demand because it has a .level property,
      // so its descendant inherits FINER
      val deep = Logger.getLogger("shim.cfg2.a.b")
      assert(deep.isLoggable(Level.FINER))
      assertEquals(deep.getParent().getName(), "shim.cfg2")
      assert(!Logger.getLogger("shim.cfg3").getUseParentHandlers())
      // root handlers are re-created lazily
      val hs = Logger.getLogger("").getHandlers()
      assertEquals(hs.length, 1)
      assert(hs(0).isInstanceOf[ConsoleHandler])
    } finally {
      mgr.removeConfigurationListener(listener)
      // restore the built-in default configuration
      mgr.readConfiguration()
    }
    assertEquals(existing.getLevel(), null)
    assertEquals(Logger.getLogger("").getLevel(), Level.INFO)
    assertEquals(Logger.getLogger("").getHandlers().length, 1)
  }
}
