/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import scala.quoted.*

/** Compile-time stand-in for pgjdbc's reflective enumeration of a class's constants
  * (`Oid.class.getFields()` + `field.getInt(null)` in OidValuesCorrectnessTest).
  *
  * Scala Native has no field reflection, so the list is built by a macro instead: one
  * `(name, value)` entry per public `Int` field declared by the module named `fqcn`. On the JVM that
  * module is pgjdbc's Java class (its `public static final int` fields), on Native the driver's
  * Scala `object` (its `final val`s), so both platforms enumerate the class actually under test, and
  * a constant added to it is picked up without editing the test.
  *
  * Differences from `getFields()`: only fields declared by the class itself (not inherited ones),
  * only `Int` fields, and source declaration order (`getFields()` has no specified order).
  *
  * After changing this macro, run `scala-native-jdbc-postgres-testsNative/clean` (and the JVM one):
  * incremental compilation may not recompile the suites that expand it.
  */
object PublicIntConstants:

  inline def of(inline fqcn: String): List[(String, Int)] = ${ ofImpl('fqcn) }

  private def ofImpl(fqcnExpr: Expr[String])(using Quotes): Expr[List[(String, Int)]] =
    import quotes.reflect.*
    val fqcn = fqcnExpr.valueOrAbort
    val module = Symbol.requiredModule(fqcn)
    // `declarations`, not `declaredFields`: on a Scala object loaded from TASTy, `declaredFields`
    // returned an empty list for the driver's `object Oid` (seen with Scala 3.3.4).
    val fields = module.moduleClass.declarations.filter { f =>
      f.isValDef && !f.flags.is(Flags.Private) && !f.flags.is(Flags.Protected) && !f.flags.is(Flags.PrivateLocal) &&
      f.privateWithin.isEmpty && f.protectedWithin.isEmpty &&
      Ref(f).tpe.widen.dealias <:< TypeRepr.of[Int]
    }
    if fields.isEmpty then report.errorAndAbort(s"No public Int fields found in $fqcn")
    Expr.ofList(fields.map(f => Expr.ofTuple((Expr(f.name), Ref(f).asExprOf[Int]))))
