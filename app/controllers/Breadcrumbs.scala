package controllers

import models.{Language, Page}
import util.Strings

object Breadcrumbs {

  /** A step of the trail: its name and its address, both in the language of the page. */
  case class Link(name: String, url: Option[String], isHome: Boolean)

  object Link {
    def apply(page: Page)(implicit language: Language): Link =
      Link(
        name = page.title,
        url = Option(page.path).filter(_.nonEmpty).map(_ => page.url),
        isHome = page == Sitemap.home
      )
  }

  def links(page: Page)(implicit language: Language): Seq[Link] = shortenIfTooLong {
    withHome {
      val linksFromSitemap = this.linksFromSitemap(page, noUrlForLastLink = true)

      if (linksFromSitemap.nonEmpty)
        linksFromSitemap
      else
        linksFromUrl(page)
    }
  }

  private def linksFromSitemap(page: Page, noUrlForLastLink: Boolean)(implicit
      language: Language
  ): Seq[Link] = {
    def linksFromSitemap(pageToTest: Page, acc: Seq[Link] = Seq()): Seq[Link] = {
      val currentLink = Link(pageToTest)

      if (pageToTest.path == page.path) {
        acc :+ (if (noUrlForLastLink) currentLink.copy(url = None) else currentLink)
      } else {
        val childAcc = if (pageToTest == Sitemap.root) acc else acc :+ currentLink
        (for {
          childPage <- pageToTest.children
          childLinks = linksFromSitemap(pageToTest = childPage, acc = childAcc)
          if childLinks.nonEmpty
        } yield childLinks).headOption.getOrElse(Seq())
      }
    }

    linksFromSitemap(pageToTest = Sitemap.root)
  }

  private def linksFromUrl(page: Page)(implicit language: Language): Seq[Link] = {
    def linksFromUrl(urlToTest: String): Seq[Link] =
      Sitemap.pageByPath(urlToTest) match {
        case Some(sitemapPage) =>
          // The root of the sitemap has no name: it is not a step of the trail
          linksFromSitemap(sitemapPage, noUrlForLastLink = false).filter(_.name.nonEmpty)
        case None =>
          val slashIndex = urlToTest.lastIndexOf("/")
          if (slashIndex < 0)
            Seq()
          else
            linksFromUrl(urlToTest.substring(0, slashIndex))
      }

    linksFromUrl(page.path) :+ Link(page).copy(url = None)
  }

  private def withHome(links: Seq[Link])(implicit language: Language): Seq[Link] =
    if (links.headOption.exists(_.isHome)) links else Link(Sitemap.home) +: links

  private def shortenIfTooLong(links: Seq[Link]): Seq[Link] = {
    val totalLength = links.map(_.name.length).sum
    if (totalLength <= TotalMaxLength || links.isEmpty) {
      links
    } else {
      val lastLinkMaxLength =
        math.max(LastLinkMinLength, TotalMaxLength - links.init.map(_.name.length).sum)
      val lastLink = links.last
      val lastLinkName =
        Strings.truncatedWithDots(lastLink.name, maxSize = lastLinkMaxLength, onWordLimit = true)
      links.init :+ lastLink.copy(name = lastLinkName)
    }
  }

  private val TotalMaxLength = 50
  private val LastLinkMinLength = 10
}
