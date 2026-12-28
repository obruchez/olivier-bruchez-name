package models

/** One version of a text of the data.
  *
  * @param language
  *   None when the data does not say (an entry that was just added)
  * @param automatic
  *   true for a machine translation that has not been reviewed
  */
case class Version[+A](value: A, language: Option[Language], automatic: Boolean = false) {

  /** The language to declare in the page (lang attribute) when it is not the page's own. */
  def foreignTo(language: Language): Option[Language] = this.language.filter(_ != language)

  def map[B](f: A => B): Version[B] = copy(value = f(value))
}

/** A text of the data in the languages it exists in: the original, and possibly its translation. */
case class Localized[+A](versions: Seq[Version[A]]) {

  /** Whether the version shown in a language is a machine translation. */
  def automaticIn(language: Language): Boolean = in(language).exists(_.automatic)

  def isEmpty: Boolean = versions.isEmpty
  def nonEmpty: Boolean = versions.nonEmpty

  /** The version written by hand (the first one, should there be two). */
  def original: Option[Version[A]] = versions.find(!_.automatic).orElse(versions.headOption)

  /** What to show on a page in `language`: the version in that language, else the original. */
  def in(language: Language): Option[Version[A]] =
    versions.find(_.language.contains(language)).orElse(original)

  def map[B](f: A => B): Localized[B] = Localized(versions.map(_.map(f)))
}

object Localized {
  val empty: Localized[Nothing] = Localized(Seq())

  def single[A](value: A, language: Option[Language] = None): Localized[A] =
    Localized(Seq(Version(value, language)))
}

/** A comment, a description... as HTML. */
type Text = Localized[HtmlContent]
