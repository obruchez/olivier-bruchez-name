package models

import org.joda.time.ReadablePartial
import util.Date._
import util.Slug

abstract class ListItem(
    val date: ReadablePartial,
    val shortRepresentation: HtmlContent,
    val itemSlug: Option[String],
    val itemUrl: Option[String],
    val next: Boolean = false
) {
  type T <: ListItem

  def noDate: Boolean = date.emptyDate

  /** The item in one line. Only the items that are worded differently in French say so here. */
  def representation(implicit language: Language): HtmlContent = shortRepresentation

  /** Planned for a known day in the future (a booked concert, a trip): kept out of the list itself
    * and announced on the home page.
    */
  def upcoming: Boolean = next && date.isoString.length == 10

  /** Cover/poster, as a path relative to the images directory, e.g. "books/Le Horla.jpg". */
  def image: Option[String] = None

  /** Page the cover links to, e.g. the photo in its Flickr album. */
  def imageUrl: Option[String] = None

  /** Every image of the item, the cover first: what the viewer shows. */
  def images: Seq[ItemImage] = image.map(ItemImage(_, source = imageUrl)).toSeq

  /** The image of the item in a mosaic. A mosaic takes images of any shape: when the cover is a
    * photo on a blurred background of itself, made to fit the upright frame of the list, the photo
    * itself is used.
    */
  def mosaicImage: Option[String] = images.headOption.flatMap(_.whole).orElse(image)

  def withNext(next: Boolean): T
  def withSlug(slug: Option[String]): T
  def withUrl(url: Option[String]): T
}

object ListItem {
  def slug(listItem: ListItem, allListItems: Seq[ListItem]): String = {
    val candidateSlug = listItem.date.yyyymmddString

    val listItemsWithSameDate = allListItems.reverse.filter(_.date.yyyymmddString == candidateSlug)

    if (listItemsWithSameDate.size == 1) {
      candidateSlug
    } else {
      candidateSlug + "-" + (listItemsWithSameDate.indexOf(listItem) + 1)
    }
  }
}

case class ListItems(listItems: Seq[ListItem], fetchable: Fetchable) {
  def withUrls(page: Page): ListItems = copy(listItems = ListItems.withUrls(listItems)(page))
}

object ListItems {

  /** The entries of a list page by year, the most recent year first, each year in the order of the
    * file. An entry with no year that is placed among dated ones keeps its place: it is listed
    * under the year of the next dated entry below it (a season watched "around then", between two
    * others). Only the entries with no year and nothing dated below them are left undated.
    */
  def byListingYear[A](entries: Seq[(ListItem, A)]): Seq[(Option[Int], Seq[(ListItem, A)])] = {
    val years =
      entries.scanRight(Option.empty[Int])((entry, below) => entry._1.date.year.orElse(below)).init

    entries
      .zip(years)
      .groupBy(_._2)
      .toSeq
      .sortBy(_._1)
      .reverse
      .map { case (year, group) => year -> group.map(_._1) }
  }

  extension [L <: ListItem { type T = L }](listItems: Seq[L]) {
    def withNextFlags: Seq[L] = {
      val headItemWithNoDateCount =
        listItems.takeWhile(li => li.date.emptyDate || li.date.futureDate).size

      listItems.zipWithIndex.map { case (listItem, index) =>
        listItem.withNext(next = index < headItemWithNoDateCount)
      }
    }

    def withSlugs: Seq[L] =
      listItems.map(listItem => listItem.withSlug(Some(ListItem.slug(listItem, listItems))))
  }

  extension (listItems: Seq[ListItem]) {
    def withUrls(page: Page): Seq[ListItem] =
      listItems.map { listItem =>
        listItem.withUrl(listItem.itemSlug.map(itemSlug => Slug.withBaseUrl(page.path, itemSlug)))
      }
  }
}
