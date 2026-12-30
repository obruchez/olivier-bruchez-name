package models

import play.api.libs.typedmap.TypedKey
import play.api.mvc.{Call, RequestHeader}

import java.util.Locale

/** The two languages of the site. English keeps the addresses the site always had; French has the
  * same addresses under /fr.
  */
enum Language(val code: String, val prefix: String) {
  case English extends Language("en", "")
  case French extends Language("fr", "/fr")

  def other: Language = if (this == English) French else English

  def locale: Locale = Locale.forLanguageTag(code)

  /** Address in this language of a page of the site, given by its path (e.g. "/movies#2026"). */
  def url(path: String): String =
    if (Language.hasLanguages(path)) prefix + path else path

  def url(call: Call): String = url(call.url)
}

object Language {
  val Default: Language = English

  def fromCode(code: String): Option[Language] =
    Language.values.find(_.code == code.trim.toLowerCase)

  /** The language a long text is written in, for the texts of the data that do not state theirs
    * (the notes of a book): the one whose most common words it holds the most. None when the text
    * is too short to tell.
    */
  def guess(text: String): Option[Language] = {
    val words = WordPattern.findAllIn(text.toLowerCase).toSeq
    val french = words.count(FrenchWords)
    val english = words.count(EnglishWords)

    if (french + english < 10) None else Some(if (french > english) French else English)
  }

  private val WordPattern = """\p{L}+""".r
  private val FrenchWords =
    Set(
      "le",
      "la",
      "les",
      "des",
      "est",
      "une",
      "dans",
      "qui",
      "que",
      "pour",
      "pas",
      "sur",
      "avec",
      "nous",
      "sont",
      "et",
      "du",
      "au",
      "ce",
      "il"
    )
  private val EnglishWords =
    Set(
      "the",
      "and",
      "of",
      "is",
      "to",
      "that",
      "in",
      "it",
      "with",
      "for",
      "are",
      "was",
      "this",
      "be",
      "as",
      "not",
      "we",
      "you",
      "by",
      "or"
    )

  /** Set by the request handler when the address starts with the prefix of a language. */
  val Attribute: TypedKey[Language] = TypedKey("language")

  def of(request: RequestHeader): Language = request.attrs.get(Attribute).getOrElse(Default)

  // Files and feeds exist once, whatever the language
  private val SinglePaths =
    Seq(
      "/feed.xml",
      "/blog/feed.xml",
      "/robots.txt",
      "/sitemap.xml",
      "/reload",
      "/cv/pdf",
      "/cv/word"
    )
  private val SinglePrefixes =
    Seq("/assets/", "/covers/", "/pictures/", "/mosaics/", "/blog/images/")
  private val Certificate = "/courses/[^/]+/certificate".r

  /** True for the path of a page (which exists in each language), false for a file or an address
    * outside the site.
    */
  def hasLanguages(path: String): Boolean = {
    val withoutFragment = path.takeWhile(c => c != '#' && c != '?')

    path.startsWith("/") && !path.startsWith("//") &&
    !SinglePaths.contains(withoutFragment) &&
    !SinglePrefixes.exists(withoutFragment.startsWith) &&
    !Certificate.matches(withoutFragment)
  }

  /** Language and path without its prefix, for a path that starts with the prefix of a language. */
  def fromPath(path: String): Option[(Language, String)] =
    Language.values
      .filter(_.prefix.nonEmpty)
      .flatMap { language =>
        val rest =
          if (path == language.prefix) Some("/")
          else if (path.startsWith(language.prefix + "/"))
            Some(path.substring(language.prefix.length))
          else None

        rest.filter(hasLanguages).map(language -> _)
      }
      .headOption
}
