package models

import play.api.i18n.{Lang, MessagesApi}

/** The texts of the interface, kept in conf/messages (English) and conf/messages.fr (French).
  *
  * In those files an apostrophe is written twice ('') and {0}, {1}... stand for the arguments.
  */
object Ui {
  // Set once at startup by Startup, before any page is served
  @volatile var messagesApi: MessagesApi = scala.compiletime.uninitialized

  def apply(key: String, arguments: Any*)(implicit language: Language): String = {
    // Numbers are passed as text: a year must not come out as "2,026"
    val text = messagesApi(key, arguments.map(_.toString)*)(using Lang(language.locale))

    // In French, the space before a colon, a question mark... never ends a line
    if (language == Language.French) HtmlContent.frenchSpaces(text, "\u00a0") else text
  }

  /** The text under `key`.one or `key`.other, according to the count (which is its argument {0}).
    * In French, zero is singular.
    */
  def count(key: String, count: Int, arguments: Any*)(implicit language: Language): String = {
    val singular = count == 1 || (count == 0 && language == Language.French)
    apply(key + (if (singular) ".one" else ".other"), (count +: arguments)*)
  }

  def has(key: String)(implicit language: Language): Boolean =
    messagesApi.isDefinedAt(key)(using Lang(language.locale))

  /** Whether the texts of a page (the keys that start with `page`.) are a machine translation in
    * this language. The file of that language says so with a line "`page`.translation = auto",
    * which Olivier removes once he has read the texts and made them his own.
    */
  def automatic(page: String)(implicit language: Language): Boolean =
    has(page + ".translation")
}

/** A name shown to the visitor: either a key of the interface texts, or a text that is the same in
  * every language (the title of a book, of a blog post...).
  */
sealed trait Label {
  def in(language: Language): String
}

object Label {
  case class Key(key: String) extends Label {
    def in(language: Language): String = Ui(key)(using language)
  }

  case class Fixed(text: String) extends Label {
    def in(language: Language): String = text
  }
}
