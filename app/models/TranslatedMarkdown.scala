package models

import java.net.URL
import scala.util._

/** A page written in Markdown in one language (markdown/votes.md), with its translation in a second
  * file next to it (markdown/votes.en.md) when there is one.
  */
object TranslatedMarkdown {

  /** The introductions and the texts of the page, the original first.
    *
    * @param improved
    *   what the page does to its text once it is HTML (the votes mark up their answers)
    */
  def versions(
      originalUrl: URL,
      translationUrl: URL,
      original: Language,
      translated: Language,
      improved: HtmlContent => HtmlContent = identity
  ): Try[(Localized[Introduction], Text)] =
    for {
      markdown <- MarkdownContent(originalUrl)
      (introduction, content) <- version(markdown, original, automatic = false, improved)
    } yield {
      // No translation yet, or one that cannot be read: the original alone
      val translation = MarkdownContent(noCache(translationUrl)).toOption.flatMap { markdown =>
        version(
          MarkdownContent(markdown.lines.filterNot(isMark)),
          translated,
          automatic = markdown.lines.exists(isMark),
          improved
        ).toOption
      }

      (
        Localized(Seq(introduction) ++ translation.map(_._1)),
        Localized(Seq(content) ++ translation.map(_._2))
      )
    }

  /** In the translation, each section made by the translation tool starts with a line that
    * remembers the original it was made from: <!-- translation="auto" of="..." --> A quotation
    * translated with the text around it is followed by <translated/>, which the page shows as a
    * mark (HtmlContent.withTranslatedMarks).
    */
  private def isMark(line: String): Boolean =
    line.trim.startsWith("<!--") && line.contains("translation=\"auto\"")

  private def noCache(url: URL): URL =
    if (url.getProtocol.startsWith("http"))
      util.Url.parse(url.toString + "?_=" + System.currentTimeMillis())
    else url

  private def version(
      markdown: MarkdownContent,
      language: Language,
      automatic: Boolean,
      improved: HtmlContent => HtmlContent
  ): Try[(Version[Introduction], Version[HtmlContent])] =
    markdown.toIntroductionAndMainContent().map { case (introductions, content) =>
      val introduction = introductions.original
        .map(_.value)
        .getOrElse(
          Introduction(HtmlContent.fromNonHtmlString(""), HtmlContent.fromNonHtmlString(""))
        )

      (
        Version(introduction, Some(language), automatic),
        Version(improved(content), Some(language), automatic)
      )
    }
}
