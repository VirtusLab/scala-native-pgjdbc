import scala.quoted.*

object Mac:
  inline def m[T]: Int = ${ impl[T] }

  private def impl[T: Type](using Quotes): Expr[Int] = Expr(1) // repro.sh edits this constant
