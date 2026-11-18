package tests

import org.postgresql.core.CommandCompleteParser
import org.postgresql.util.PSQLException

/** Ported from pgjdbc's core/CommandCompleteParserNegativeTest.java. */
class CommandCompleteParserNegativeTests extends munit.FunSuite:

  private val data: List[String] = List(
    "SELECT 0_0 42",
    "SELECT 42 0_0",
    "SELECT 0_0 0_0",
  )

  for input <- data do
    test(s"run[$input]") {
      val parser = new CommandCompleteParser()
      try
        parser.parse(input)
        fail("CommandCompleteParser should throw NumberFormatException for " + input)
      catch
        case e: PSQLException =>
          val cause = e.getCause()
          if cause == null then throw e
          if !cause.isInstanceOf[NumberFormatException] then throw e
          // NumberFormatException is expected
    }

end CommandCompleteParserNegativeTests
