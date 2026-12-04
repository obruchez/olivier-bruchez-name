package models

import actors.Cache
import play.api.mvc.Call

import scala.concurrent.{ExecutionContext, Future}

/** A page of the site.
  *
  * @param label
  *   its title
  * @param path
  *   its address in the default language (English); see `url` for the other one
  */
case class Page(
    label: Label,
    path: String,
    fetchables: Seq[Fetchable] = Seq(),
    groupChildren: Seq[PageGroup] = Seq()
) {
  def children: Seq[Page] = groupChildren.flatMap(_.pages)

  def title(implicit language: Language): String = label.in(language)

  def url(implicit language: Language): String = language.url(path)
}

case class PageGroup(pages: Seq[Page], label: Option[Label] = None) {
  def title(implicit language: Language): Option[String] = label.map(_.in(language))
}

object Page {

  /** A page whose title is a text of the interface (`key`), with the data it shows. */
  def apply(key: String, fetchable: Fetchable, call: Call): Page =
    Page(Label.Key(key), call.url, fetchables = Seq(fetchable))

  def apply(key: String, call: Call): Page =
    Page(Label.Key(key), call.url)

  def apply(key: String, call: Call, groupChildren: Seq[PageGroup]): Page =
    Page(Label.Key(key), call.url, groupChildren = groupChildren)

  /** Introduction and number of (past) list items of each page, from its first fetchable. */
  def summariesFromPages(
      pages: Seq[Page]
  )(implicit ec: ExecutionContext, language: Language): Future[Map[Page, PageSummary]] =
    Future
      .sequence(pages.map { page =>
        val summaryFuture = page.fetchables.headOption match {
          case Some(fetchable) =>
            Cache.get(fetchable).map { cacheable =>
              val pastItems = cacheable.listItems.filterNot(_.next)
              PageSummary(cacheable.introduction, pastItems.size, pastItems.headOption)
            }
          case None =>
            Future.successful(PageSummary(None, 0, None))
        }
        summaryFuture.map(page -> _)
      })
      .map(_.toMap)
}

case class PageSummary(
    introduction: Option[Introduction],
    itemCount: Int,
    latestItem: Option[ListItem]
)

object PageGroup {
  def singlePageGroup(pages: Page*): Seq[PageGroup] = Seq(PageGroup(pages = pages.toSeq))
}
