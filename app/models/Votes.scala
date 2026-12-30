package models

import util._

import scala.util._

/** My votes, written in French (markdown/votes.md), with a translation next to it
  * (markdown/votes.en.md) when there is one.
  */
case class Votes(override val introductions: Localized[Introduction], contents: Text)
    extends Cacheable {

  /** How many days there was a vote on, year by year. The days are read in the titles of the
    * original, in French ("Votation fédérale du 29 novembre 2026"): a federal and a cantonal vote
    * on the same day count once.
    */
  lazy val dayCountsByYear: Map[Int, Int] = {
    import scala.jdk.CollectionConverters._

    val days = contents.original.toSeq
      .flatMap { original =>
        org.jsoup.Jsoup.parse(original.value.htmlString).select("h2").eachText().asScala.toSeq
      }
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

  private val translationUrl = Configuration.baseUrlWithFile("markdown/votes.en.md").get

  override def fetch(): Try[Votes] =
    TranslatedMarkdown
      .versions(
        sourceUrlWithNoCacheParameter,
        translationUrl,
        original = Language.French,
        translated = Language.English,
        improved = withMarkedAnswers
      )
      .map { case (introductions, contents) => Votes(introductions, contents) }

  // "29 novembre 2026", "1er mars 2026"
  private val Day = """(\d{1,2}(?:er)?\s+\p{L}+\s+(\d{4}))""".r

  // "Oui. Résultat : non (54.79%)." right after a question ("Yes. Result: no (54.79%)." in the
  // translation): my vote and the outcome, marked up so that they can be told apart from the question
  // at a glance
  private val Answer =
    """<p>(Oui|Non|Yes|No|\?)\. (Résultat|Result)(?:&nbsp;| )?:(?:&nbsp;| )(\S+) \(([^)]*)\)\.?</p>""".r

  private def withMarkedAnswers(content: HtmlContent): HtmlContent = {
    val updatedString = Answer.replaceAllIn(
      content.htmlString,
      m => {
        val french = m.group(2) == "Résultat"

        val cssClass = m.group(1) match {
          case "Oui" | "Yes" => "vote-yes"
          case "Non" | "No"  => "vote-no"
          case _             => "vote-unknown"
        }

        val result = m.group(3) match {
          case "?"     => if (french) "Résultat à venir" else "Result to come"
          case outcome =>
            if (french) s"Résultat&nbsp;: $outcome (${m.group(4)})"
            else s"Result: $outcome (${m.group(4)})"
        }

        scala.util.matching.Regex.quoteReplacement(
          s"""<p class="vote"><span class="vote-mine $cssClass">${m.group(
              1
            )}</span> <span class="vote-result">$result</span></p>"""
        )
      }
    )

    content.copy(htmlString = updatedString)
  }
}
