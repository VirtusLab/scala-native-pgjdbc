import scala.quoted.*

object Fields:
  /** "declaredFields=[..] declarations(vals)=[..]" for the module class of the named object, at compile time. */
  inline def of(inline name: String): String = ${ impl('name, false) }

  /** Same, but calls `declarations` before `declaredFields`. */
  inline def ofDeclarationsFirst(inline name: String): String = ${ impl('name, true) }

  private def impl(name: Expr[String], declarationsFirst: Boolean)(using Quotes): Expr[String] =
    import quotes.reflect.*
    val cls = Symbol.requiredModule(name.valueOrAbort).moduleClass
    if declarationsFirst then cls.declarations
    val fields = cls.declaredFields.map(_.name).sorted
    val vals = cls.declarations.filter(_.isValDef).map(_.name).sorted
    Expr(s"declaredFields=${fields.mkString("[", ",", "]")} declarations(vals)=${vals.mkString("[", ",", "]")}")
