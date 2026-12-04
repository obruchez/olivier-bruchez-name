package models

import util._

import java.net.URL
import scala.util._

case class Votes(override val introductions: Localized[Introduction], content: HtmlContent)
    extends Cacheable {

  /** How many days there was a vote on, year by year. The days are read in the titles ("Votation
    * fédérale du 29 novembre 2026"): a federal and a cantonal vote on the same day count once.
    */
  lazy val dayCountsByYear: Map[Int, Int] = {
    import scala.jdk.CollectionConverters._

    val days = org.jsoup.Jsoup
      .parse(content.htmlString)
      .select("h2")
      .eachText()
      .asScala
      .toSeq
      .flatMap(Votes.Day.findFirstMatchIn(_))
      .map(day => day.group(1) -> day.group(2).toInt)
      .distinct

    days.groupBy(_._2).map { case (year, daysOfYear) => year -> daysOfYear.size }
  }
}

object Votes extends Fetchable {
  type C = Votes

  override val name = "Votes"
  override val sourceUrl = Configuration.baseUrlWithFile("markdown/votes.md").get

  override def fetch(): Try[Votes] = apply(sourceUrlWithNoCacheParameter)

  def apply(url: URL): Try[Votes] =
    for {
      markdownContent <- MarkdownContent(url)
      (introduction, content) <- markdownContent.toIntroductionAndMainContent
    } yield Votes(introduction, withMarkedAnswers(content))

  // "29 novembre 2026", "1er mars 2026"
  private val Day = """(\d{1,2}(?:er)?\s+\p{L}+\s+(\d{4}))""".r

  // "Oui. Résultat : non (54.79%)." right after a question: my vote and the outcome, marked up so
  // that they can be told apart from the question at a glance
  private val Answer =
    """<p>(Oui|Non|\?)\. Résultat(?:&nbsp;| ):(?:&nbsp;| )(\S+) \(([^)]*)\)\.?</p>""".r

  private def withMarkedAnswers(content: HtmlContent): HtmlContent = {
    val updatedString = Answer.replaceAllIn(
      content.htmlString,
      m => {
        val (vote, cssClass) = m.group(1) match {
          case "Oui" => ("Oui", "vote-yes")
          case "Non" => ("Non", "vote-no")
          case _     => ("?", "vote-unknown")
        }

        val result = m.group(2) match {
          case "?"     => """<span class="vote-result">Résultat à venir</span>"""
          case outcome =>
            s"""<span class="vote-result">Résultat&nbsp;: $outcome (${m.group(3)})</span>"""
        }

        scala.util.matching.Regex.quoteReplacement(
          s"""<p class="vote"><span class="vote-mine $cssClass">$vote</span> $result</p>"""
        )
      }
    )

    content.copy(htmlString = updatedString)
  }
}
