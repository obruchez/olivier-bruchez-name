package controllers

import actors.Cache
import models._
import models.ListItems._
import models.blog.{Post, Posts}
import models.statistics.{OtherFigures, YearFigure, YearlyReview}
import play.api.mvc._
import util.Thumbnails

import java.util.concurrent.RejectedExecutionException
import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}
import scala.util.Try

/** What a yearly review is made of: which lists, in which order, under which names. */
object YearlyReviews {

  /** One line of a review.
    *
    * @param url
    *   where the entries of the year are
    * @param unit
    *   what is counted, when the name of the list does not say it ("seasons" for the TV shows), in
    *   the language of the page
    * @param mosaic
    *   the covers or posters of the entries of the year, as one image
    */
  case class Row(
      page: Page,
      url: String,
      unit: Option[String],
      figure: YearFigure,
      mosaic: Option[ListMosaics.View] = None
  )

  def page(year: Int)(implicit language: Language): Page =
    Page(Label.Fixed(Ui("page.year", year)), routes.YearsController.year(year).url)

  // The lists, grouped as in their index
  val listGroups: Seq[(Label, Seq[Page])] =
    for {
      group <- Sitemap.lists.groupChildren
      title <- group.label
      pages = group.pages.filter(Sitemap.listKeys.contains)
      if pages.nonEmpty
    } yield title -> pages

  val listPages: Seq[Page] = listGroups.flatMap(_._2)

  /** The lists compared year by year in the index of the reviews. */
  val indexPages: Seq[Page] = {
    import Sitemap._
    Seq(movies, books, concerts, exhibitions, plays, shows, podcasts, hikes, trips)
  }

  // Interface texts under "review.unit"
  private val units: Map[Page, String] = Map(
    Sitemap.shows -> "season",
    Sitemap.podcasts -> "episode",
    Sitemap.blog -> "post",
    Sitemap.votes -> "votingday"
  )

  def row(page: Page, url: String, figure: YearFigure)(implicit language: Language): Row =
    Row(
      page,
      url,
      units.get(page).map(unit => Ui.count(s"review.unit.$unit", figure.count).trim),
      figure
    )

  /** The post written about a year ("2025 en chiffres"), if there is one. */
  def post(posts: Seq[Post], year: Int): Option[Post] =
    posts.find(post => post.labels.contains("year in review") && post.title.startsWith(s"$year"))
}

class YearsController @Inject() (implicit
    ec: ExecutionContext,
    val controllerComponents: ControllerComponents
) extends BaseController
    with LanguageSupport {
  import YearlyReviews._

  // The entries of each list, with their addresses
  private def listItems: Future[Map[Page, Seq[ListItem]]] =
    Future
      .sequence(
        for {
          page <- listPages
          fetchable <- page.fetchables.headOption
        } yield Cache.get(fetchable).map(cacheable => page -> cacheable.listItems.withUrls(page))
      )
      .map(_.toMap)

  // The mosaic of each list for the year. The thumbnails are read: away from the threads that
  // serve pages, and a page comes without its mosaics when that cannot be done.
  private def mosaics(items: Map[Page, Seq[ListItem]], year: Int)(implicit
      language: Language
  ): Future[Map[Page, ListMosaics.View]] =
    Future
      .sequence(items.toSeq.map { case (page, pageItems) =>
        Try(
          Future(ListMosaics.ofYear(page, pageItems, year).map(page -> _))(using
            Thumbnails.requestContext
          )
        ).fold(Future.failed, identity).recover { case _: RejectedExecutionException => None }
      })
      .map(_.flatten.toMap)

  def index = Action.async { implicit request =>
    listItems.map { items =>
      val counts = YearlyReview.years.map { year =>
        year -> indexPages.map { page =>
          YearlyReview.itemsOfYear(items.getOrElse(page, Seq()), year).size
        }
      }

      Ok(views.html.years(Sitemap.years, indexPages, counts))
    }
  }

  def year(year: Int) = Action.async { implicit request =>
    if (YearlyReview.years.contains(year))
      for {
        items <- listItems
        posts <- Cache.get(Posts)
        votes <- Cache.get(Votes)
        numbers <- Cache.get(Years)
        mosaics <- mosaics(items, year)
      } yield {
        def voteCount(year: Int): Int = votes.dayCountsByYear.getOrElse(year, 0)

        // "?with=1" adds who the movies were seen with: in the data, but not said by default
        val withCompany = request.getQueryString("with").isDefined

        val blogRow =
          row(
            Sitemap.blog,
            s"${Sitemap.blog.url}#$year",
            YearlyReview.figure(posts.listItems, year)
          )
        val votesRow =
          row(
            Sitemap.votes,
            Sitemap.votes.url,
            YearFigure(
              count = voteCount(year),
              change = YearlyReview.change(year, voteCount, votes.dayCountsByYear.keys.minOption)
            )
          )

        val groups =
          listGroups.zipWithIndex
            .map { case ((title, pages), index) =>
              val rows = pages.map { page =>
                row(
                  page,
                  s"${page.url}#$year",
                  YearlyReview.figure(items.getOrElse(page, Seq()), year, withCompany)
                ).copy(mosaic = mosaics.get(page))
              }
              // The blog and the votes are not lists: they close the last group
              title -> (if (index == listGroups.size - 1) rows ++ Seq(blogRow, votesRow) else rows)
            }
            .map { case (title, rows) => title -> rows.filter(_.figure.count > 0) }
            .filter(_._2.nonEmpty)

        Ok(
          views.html.year(
            YearlyReviews.page(year),
            year,
            YearlyReview.years,
            groups,
            OtherFigures(numbers.numbers, year),
            post(posts.listItems, year),
            query = if (withCompany) "?with=1" else ""
          )
        )
      }
    else
      Future.successful(NotFound(views.html.notFound(request.path)))
  }
}
