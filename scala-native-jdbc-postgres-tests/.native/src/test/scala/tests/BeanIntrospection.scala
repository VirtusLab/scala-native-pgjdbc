/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import scala.quoted.*

/** Compile-time stand-in for `java.beans.Introspector.getBeanInfo(cls).getPropertyDescriptors()` on
  * Scala Native, which has neither java.beans nor `Method.invoke`.
  *
  * It applies the basic JavaBeans naming rules to the public instance methods of `T` (inherited ones
  * included):
  *   - read method: `getX()` with a non-void result, or `isX()` returning `boolean` (preferred over
  *     `getX()`);
  *   - write method: `setX(v)` with one parameter and a void result;
  *   - property name: `Introspector.decapitalize(X)`.
  *
  * It is an approximation of Introspector, not a reimplementation. Known differences:
  *   - getter/setter pairing: when the property has a read method, the setter whose parameter type is
  *     the same type (`=:=`, after dropping `| Null`, which the JVM erases) as the getter's result is
  *     used, and none when no setter matches. Introspector's rules are type-assignability based
  *     (`isAssignableFrom`) and differ for covariant or widened types;
  *   - without a read method, the first `setX` overload found is used; Introspector has its own
  *     (unspecified) preference among overloaded setters;
  *   - no indexed properties (`getX(int)` / `setX(int, v)`), which Introspector reports as
  *     `IndexedPropertyDescriptor`;
  *   - generic methods (type parameters) and parameterless Scala `def`s (no `()`) are not considered,
  *     nor are methods with more than one parameter list;
  *   - qualified-private members (`private[pkg]`, `protected[pkg]`), which are public in bytecode and
  *     so visible to Introspector, are excluded;
  *   - methods declared by Any/AnyRef (`getClass`) are left out, so there is no read-only "class"
  *     property as Introspector reports.
  * None of these cases occurs among the properties of the driver's data-source beans
  * (`PGSimpleDataSource` and its `BaseDataSource` hierarchy), so it is sufficient for
  * PGPropertyTests.dataSourceProperties, its only caller.
  *
  * After changing this macro, run `scala-native-jdbc-postgres-testsNative/clean`: incremental
  * compilation did not recompile the suites that expand it (seen with sbt 1.x / Scala 3.3.4).
  */
object BeanIntrospection:

  inline def properties[T]: Array[BeanProperty] = ${ propertiesImpl[T] }

  /** java.beans.Introspector.decapitalize. */
  def decapitalize(name: String): String =
    if name.isEmpty then name
    else if name.length > 1 && name.charAt(1).isUpper && name.charAt(0).isUpper then name
    else s"${name.charAt(0).toLower}${name.substring(1)}"

  private def propertiesImpl[T: Type](using Quotes): Expr[Array[BeanProperty]] =
    import quotes.reflect.*

    val tpe = TypeRepr.of[T]
    val cls = tpe.typeSymbol
    val excludedOwners = Set(defn.AnyClass, defn.AnyRefClass, defn.ObjectClass)

    def isPublic(m: Symbol): Boolean =
      !m.flags.is(Flags.Private) && !m.flags.is(Flags.Protected) &&
        !m.flags.is(Flags.PrivateLocal) && m.privateWithin.isEmpty && m.protectedWithin.isEmpty

    def withoutNull(t: TypeRepr): TypeRepr = t.widen.dealias match
      case OrType(a, b) if b =:= TypeRepr.of[Null] => withoutNull(a)
      case OrType(a, b) if a =:= TypeRepr.of[Null] => withoutNull(b)
      case other => other

    // (method, parameter types, result type) for public, non-generic instance methods with a single
    // parameter list; one entry per name and signature (an override and what it overrides are one).
    val methods: List[(Symbol, List[TypeRepr], TypeRepr)] =
      cls.methodMembers
        .filter(m =>
          isPublic(m) && !m.isClassConstructor && !excludedOwners.contains(m.owner) &&
            !m.flags.is(Flags.Synthetic) && !m.flags.is(Flags.Artifact)
        )
        .flatMap { m =>
          tpe.memberType(m) match
            case MethodType(_, params, res) =>
              res match
                case MethodType(_, _, _) => Nil // more than one parameter list
                case _ => List((m, params, res))
            case _ => Nil
        }
        .distinctBy((m, _, _) => (m.name, m.signature))

    def isVoid(t: TypeRepr) = t =:= TypeRepr.of[Unit]
    def isBoolean(t: TypeRepr) = t =:= TypeRepr.of[Boolean]

    val getters = methods.collect {
      case (m, Nil, res) if m.name.startsWith("get") && m.name.length > 3 && !isVoid(res) =>
        (decapitalize(m.name.substring(3)), m, res, false)
      case (m, Nil, res) if m.name.startsWith("is") && m.name.length > 2 && isBoolean(res) =>
        (decapitalize(m.name.substring(2)), m, res, true)
    }
    val setters = methods.collect {
      case (m, List(p), res) if m.name.startsWith("set") && m.name.length > 3 && isVoid(res) =>
        (decapitalize(m.name.substring(3)), m, p)
    }

    // isX() wins over getX() for the same property, like Introspector.
    val readByName: Map[String, (Symbol, TypeRepr)] =
      getters.groupBy(_._1).map { (name, gs) =>
        val (_, m, res, _) = gs.find(_._4).getOrElse(gs.head)
        name -> (m, res)
      }
    val settersByName = setters.groupBy(_._1)

    val names = (readByName.keySet ++ settersByName.keySet).toList.sorted

    def readFn(m: Symbol): Expr[AnyRef => AnyRef] =
      '{ (o: AnyRef) =>
        ${
          val recv = '{ o.asInstanceOf[T] }.asTerm
          Apply(Select(recv, m), Nil).asExprOf[Any]
        }.asInstanceOf[AnyRef]
      }

    def writeFn(m: Symbol, p: TypeRepr): Expr[(AnyRef, AnyRef) => Unit] =
      p.asType match
        case '[pt] =>
          '{ (o: AnyRef, v: AnyRef) =>
            ${
              val recv = '{ o.asInstanceOf[T] }.asTerm
              Apply(Select(recv, m), List('{ v.asInstanceOf[pt] }.asTerm)).asExprOf[Unit]
            }
          }

    val props: List[Expr[BeanProperty]] = names.map { name =>
      val read = readByName.get(name)
      val candidates = settersByName.getOrElse(name, Nil)
      val write = read match
        case Some((_, res)) => candidates.find((_, _, p) => withoutNull(p) =:= withoutNull(res))
        case None => candidates.headOption
      val readExpr: Expr[(AnyRef => AnyRef) | Null] = read match
        case Some((m, _)) => readFn(m)
        case None => '{ null }
      val writeExpr: Expr[((AnyRef, AnyRef) => Unit) | Null] = write match
        case Some((_, m, p)) => writeFn(m, p)
        case None => '{ null }
      '{ new BeanProperty(${ Expr(name) }, $readExpr, $writeExpr) }
    }

    '{ Array(${ Varargs(props) }*) }
