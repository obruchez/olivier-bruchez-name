package models

import play.twirl.api.Html
import util.FileType

import java.net.URL
import scala.io.{Codec, Source}
import scala.util.Try

case class HtmlContent(htmlString: String) extends FileContent(FileType.Html) {
  def withoutRootParagraph: HtmlContent = {
    val trimmed = htmlString.trim

    if (trimmed.startsWith("<p>") && trimmed.endsWith("</p>"))
      copy(htmlString = trimmed.substring("<p>".length, trimmed.length - "</p>".length))
    else
      this
  }

  def withNonBreakingSpaces: HtmlContent = {
    val updatedString = HtmlContent.charactersWithNonBreakingSpaces.foldLeft(htmlString) {
      // not before ">": the " />" that closes a tag is left alone
      case (s, c) => s.replaceAll(s" \\$c(?!>)", s"&nbsp;$c")
    }

    copy(htmlString = updatedString)
  }

  def withCssClassAddedToHeadings(heading: String, cssClass: String): HtmlContent = {
    val quotes = "\""
    val updatedString = htmlString.replaceAll(
      s"(<$heading>.*</$heading>)",
      s"<div class=$quotes$cssClass$quotes>$$1</div>"
    )

    copy(htmlString = updatedString)
  }

  def html: Html =
    Html(htmlString)
}

object HtmlContent {
  def apply(url: URL): Try[HtmlContent] = Try {
    val markdownString = Source.fromURL(url)(using Codec("UTF-8")).mkString
    apply(markdownString)
  }

  def fromHtmlString(string: String): HtmlContent =
    apply(string)

  def fromNonHtmlString(string: String): HtmlContent =
    apply(xml.Utility.escape(string))

  /** For plain text (a title): the space before French punctuation never ends a line. */
  def textWithNonBreakingSpaces(text: String): String =
    charactersWithNonBreakingSpaces.foldLeft(text) { case (s, c) => s.replace(s" $c", s"\u00a0$c") }

  /** The spaces French puts next to its punctuation, replaced by `space`. */
  def frenchSpaces(text: String, space: String): String =
    AfterGuillemet.replaceAllIn(
      BeforePunctuation
        .replaceAllIn(text, m => java.util.regex.Matcher.quoteReplacement(space + m.group(1))),
      java.util.regex.Matcher.quoteReplacement("«" + space)
    )

  /** Every text of a page, whatever it is (a comment, the title of a work, a place...) and whatever
    * the language of the page: the space before a colon, a question mark, a slash... and the one
    * inside guillemets never end a line. Only French writes such spaces before punctuation. Tags
    * are left alone, and so is what must stay exactly as written (code, scripts).
    */
  def withFrenchSpaces(html: Html): Html = {
    val matcher = Segment.pattern.matcher(html.body)
    val result = new java.lang.StringBuilder(html.body.length + 1024)

    while (matcher.find()) {
      val segment = matcher.group()
      result.append(if (segment.startsWith("<")) segment else frenchSpaces(segment, "&nbsp;"))
    }

    Html(result.toString)
  }

  /** The data is written with the characters of a keyboard: the straight apostrophe, three dots. A
    * page shows the ones of a printed text: the curly apostrophe (’), the ellipsis (…), and curly
    * marks around what is between single quotes (‘like this’). Minutes and feet (4'33") are left
    * alone; the apostrophe between thousands (20'000) is not.
    */
  def typographic(text: String): String = {
    val withEllipses = Ellipsis.replaceAllIn(text, "…")

    if (!withEllipses.contains('\'')) withEllipses
    else {
      val result = new java.lang.StringBuilder(withEllipses.length)

      def isOpening(index: Int): Boolean = {
        val before = if (index == 0) ' ' else withEllipses.charAt(index - 1)
        val after = if (index + 1 < withEllipses.length) withEllipses.charAt(index + 1) else ' '

        (before.isWhitespace || before == '\u00a0' || OpeningMarks.indexOf(before) >= 0) &&
        after.isLetter && isClosed(index + 1)
      }

      // Something is between single quotes only if a closing one comes later: one that ends a word
      def isClosed(from: Int): Boolean =
        (from until withEllipses.length).exists { index =>
          withEllipses.charAt(index) == '\'' && index > from && {
            val before = withEllipses.charAt(index - 1)
            val after = if (index + 1 < withEllipses.length) withEllipses.charAt(index + 1) else ' '

            !before.isWhitespace && !after.isLetterOrDigit
          }
        }

      // 20'000: the apostrophe that separates thousands, followed by exactly three digits
      def isThousands(index: Int): Boolean =
        withEllipses.drop(index + 1).takeWhile(_.isDigit).length == 3

      for (index <- 0 until withEllipses.length) {
        val character = withEllipses.charAt(index)

        if (character != '\'') result.append(character)
        else {
          val before = if (index == 0) ' ' else withEllipses.charAt(index - 1)
          val after = if (index + 1 < withEllipses.length) withEllipses.charAt(index + 1) else ' '

          if (before.isDigit && !after.isLetter && !isThousands(index)) result.append('\'')
          else if (isOpening(index)) result.append('‘')
          else result.append('’')
        }
      }

      result.toString
    }
  }

  /** The same for every text of a page. Tags are left alone, and so is what must stay exactly as
    * written (code, scripts).
    */
  def withTypography(html: Html): Html = {
    val matcher = Segment.pattern.matcher(html.body)
    val result = new java.lang.StringBuilder(html.body.length + 64)

    while (matcher.find()) {
      val segment = matcher.group()
      result.append(
        if (segment.startsWith("<")) segment
        else typographic(ApostropheEntity.replaceAllIn(segment, "'"))
      )
    }

    Html(result.toString)
  }

  /** In a machine translation, a quotation that was translated with the text around it is followed
    * by <translated/>, in the XML files as in the Markdown ones. That element is replaced here by
    * the mark of a machine translation, for the whole page at once.
    */
  val TranslatedElement = "translated"

  def withTranslatedMarks(html: Html, mark: => Html): Html =
    if (html.body.contains("<" + TranslatedElement))
      Html(
        Translated
          .replaceAllIn(html.body, _ => java.util.regex.Matcher.quoteReplacement(mark.body.trim))
      )
    else html

  /** A link of the data to a page of the site ("/blog/2008/03/...", "/movies#2026") is written
    * once, as the address in English: on a page in another language, it leads to the page in that
    * language. A link that names the language of its target (hreflang) is left alone: it leads to
    * the other version on purpose.
    */
  def withLocalLinks(html: Html)(implicit language: Language): Html =
    if (language.prefix.isEmpty) html
    else
      Html(
        LocalLink.replaceAllIn(
          html.body,
          m => {
            val (tag, path) = (m.group(0), m.group(1))
            val leftAlone =
              tag.contains("hreflang=") || Language.fromPath(path).nonEmpty ||
                !Language.hasLanguages(path)

            java.util.regex.Matcher.quoteReplacement(
              if (leftAlone) tag
              else tag.replace(s"""href="$path"""", s"""href="${language.url(path)}"""")
            )
          }
        )
      )

  private val LocalLink = """<a\b[^>]*?\shref="(/[^"]*)"[^>]*>""".r

  private val Translated =
    s"\\s*<$TranslatedElement\\s*/>|\\s*<$TranslatedElement>\\s*</$TranslatedElement>".r

  private val Segment = "(?is)<(script|style|pre|code|textarea)\\b.*?</\\1>|<[^>]*>|[^<]+".r
  // The slash too: "Basel / Berlin" does not start a line with its slash
  private val BeforePunctuation = " ([:;!?»/])".r

  // The first three dots of a row: "...." is an ellipsis and the full stop of its sentence
  private val Ellipsis = """(?<!\.)\.\.\.""".r
  // The apostrophe as templates and XML write it
  private val ApostropheEntity = "&#x27;|&#39;|&apos;".r
  // What can stand right before an opening quotation mark
  private val OpeningMarks = "([{«“\"‘-/"
  private val AfterGuillemet = "« ".r

  private val charactersWithNonBreakingSpaces = Seq(';', ':', '!', '?', '/', '–', '—', '»')
}
