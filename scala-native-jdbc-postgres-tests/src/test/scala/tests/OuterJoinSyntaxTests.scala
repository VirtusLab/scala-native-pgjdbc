/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.Arrays

/**
 * Ported from pgjdbc's OuterJoinSyntaxTest.java.
 * Executes queries with outer join syntax. The joined tables are encapsulated with parenthesis.
 */
class OuterJoinSyntaxTests extends BaseTest:

  private def testOuterJoinSyntax(con: Connection, theQuery: String, expectedResult: java.util.List[String]): Unit =
    val st = con.createStatement()
    try
      val rs = st.executeQuery(theQuery)
      try
        assertEquals(
          TestUtil.join(TestUtil.resultSetToLines(rs)),
          TestUtil.join(expectedResult),
          s"SQL $theQuery"
        )
      finally TestUtil.closeQuietly(rs)
    finally TestUtil.closeQuietly(st)

  conn.test("testOuterJoinSyntaxWithSingleJoinAndWithoutOj") { con =>
    testOuterJoinSyntax(
      con,
      "select t1.id as t1_id, t1.text as t1_text,"
        + " t2.id as t2_id, t2.text as t2_text"
        + " from (values (1, 'one'), (2, 'two')) as t1 (id, text)"
        + " left outer join (values (1, 'a'), (3, 'b')) as t2 (id, text) on (t1.id = t2.id)",
      Arrays.asList("1,one,1,a", "2,two,null,null")
    )
  }

  conn.test("testOuterJoinSyntaxWithMultipleJoinsAndWithoutOj") { con =>
    testOuterJoinSyntax(
      con,
      "select t1.id as t1_id, t1.text as t1_text,"
        + " t2.id as t2_id, t2.text as t2_text,"
        + " t3.id as t3_id, t3.text as t3_text"
        + " from (values (1, 'one'), (2, 'two')) as t1 (id, text)"
        + " left outer join (values (1, 'a'), (3, 'b')) as t2 (id, text) on (t1.id = t2.id)"
        + " left outer join (values (4, '1'), (2, '2')) as t3 (id, text) on (t2.id = t3.id)",
      Arrays.asList("1,one,1,a,null,null", "2,two,null,null,null,null")
    )
  }

  conn.test("testOuterJoinSyntaxWithSingleJoinAndWithOj") { con =>
    testOuterJoinSyntax(
      con,
      "select t1.id as t1_id, t1.text as t1_text,"
        + " t2.id as t2_id, t2.text as t2_text"
        + " from {oj (values (1, 'one'), (2, 'two')) as t1 (id, text)"
        + " left outer join (values (1, 'a'), (3, 'b')) as t2 (id, text) on (t1.id = t2.id) }",
      Arrays.asList("1,one,1,a", "2,two,null,null")
    )
  }

  conn.test("testOuterJoinSyntaxWithMultipleJoinsAndWithOj") { con =>
    testOuterJoinSyntax(
      con,
      "select t1.id as t1_id, t1.text as t1_text,"
        + " t2.id as t2_id, t2.text as t2_text,"
        + " t3.id as t3_id, t3.text as t3_text"
        + " from {oj (values (1, 'one'), (2, 'two')) as t1 (id, text)"
        + " left outer join (values (1, 'a'), (3, 'b')) as t2 (id, text) on (t1.id = t2.id)"
        + " left outer join (values (1, '1'), (2, '2')) as t3 (id, text) on (t2.id = t3.id)}",
      Arrays.asList("1,one,1,a,1,1", "2,two,null,null,null,null")
    )
  }

  conn.test("testOuterJoinSyntaxWithMultipleJoinsAndWithOj2") { con =>
    // multiple joins with oj and missing space character after oj
    testOuterJoinSyntax(
      con,
      "select t1.id as t1_id, t1.text as t1_text,"
        + " t2.id as t2_id, t2.text as t2_text,"
        + " t3.id as t3_id, t3.text as t3_text"
        + " from {oj(values (1, 'one'), (2, 'two')) as t1 (id, text)"
        + " left outer join (values (1, 'a'), (3, 'b')) as t2 (id, text) on (t1.id = t2.id)"
        + " left outer join (values (4, '1'), (2, '2')) as t3 (id, text) on (t2.id = t3.id)}",
      Arrays.asList("1,one,1,a,null,null", "2,two,null,null,null,null")
    )
  }

  conn.test("testOuterJoinSyntaxWithMultipleJoinsAndWithOj3") { con =>
    // multiple joins with oj and missing space character after oj and some more parenthesis
    testOuterJoinSyntax(
      con,
      "select t1.id as t1_id, t1.text as t1_text,"
        + " t2.id as t2_id, t2.text as t2_text,"
        + " t3.id as t3_id, t3.text as t3_text"
        + " from {oj(((values (1, 'one'), (2, 'two')) as t1 (id, text)"
        + " left outer join (values (1, 'a'), (3, 'b')) as t2 (id, text) on (t1.id = t2.id))"
        + " left outer join (values (1, '1'), (4, '2')) as t3 (id, text) on (t2.id = t3.id))}",
      Arrays.asList("1,one,1,a,1,1", "2,two,null,null,null,null")
    )
  }

end OuterJoinSyntaxTests
