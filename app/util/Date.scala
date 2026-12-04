package util

import models.Language
import org.joda.time._

import java.text.DateFormatSymbols

import scala.util._

object Date {
  def partialFromYyyymmddString(string: String): Try[Partial] = Try {
    // scalastyle:off magic.number
    val year = Try(string.substring(0, 4).toInt).map(DateTimeFieldType.year() -> _)
    val month = Try(string.substring(5, 7).toInt).map(DateTimeFieldType.monthOfYear() -> _)
    val day = Try(string.substring(8, 10).toInt).map(DateTimeFieldType.dayOfMonth() -> _)
    // scalastyle:on magic.number

    val validFields = Seq(year, month, day).flatMap(_.toOption)

    new Partial(validFields.map(_._1).toArray, validFields.map(_._2).toArray)
  }

  def intervalString(from: ReadablePartial, to: ReadablePartial)(implicit
      language: Language
  ): String =
    from.intervalString(to)

  implicit class PartialOps(readablePartial: ReadablePartial) {
    def yyyymmddString: String =
      DateTimeFields(readablePartial).yyyymmddString

    /** E.g. "November 4-12, 2026", in French "4-12 novembre 2026". */
    def intervalString(to: ReadablePartial)(implicit language: Language): String = {
      val fromFields = DateTimeFields(readablePartial)
      val toFields = DateTimeFields(to)

      // "November 4" or "4 novembre", and the same with the year
      def dayAndMonth(fields: DateTimeFields): String =
        language match {
          case Language.English => s"${fields.monthString(language)} ${fields.dayOfMonthString}"
          case Language.French  =>
            s"${DateTimeFields.frenchDay(fields.dayOfMonth)} ${fields.monthString(language)}"
        }

      def withYear(dayAndMonth: String, fields: DateTimeFields): String =
        language match {
          case Language.English => s"$dayAndMonth, ${fields.yearString}"
          case Language.French  => s"$dayAndMonth ${fields.yearString}"
        }

      if (fromFields.yyyymmddValuesAllDefined && toFields.yyyymmddValuesAllDefined) {
        if (fromFields.year != toFields.year)
          language match {
            case Language.English =>
              s"${withYear(dayAndMonth(fromFields), fromFields)}-${withYear(dayAndMonth(toFields), toFields)}"
            case Language.French =>
              s"${withYear(dayAndMonth(fromFields), fromFields)} - ${withYear(dayAndMonth(toFields), toFields)}"
          }
        else if (fromFields.month != toFields.month)
          language match {
            case Language.English =>
              withYear(s"${dayAndMonth(fromFields)}-${dayAndMonth(toFields)}", fromFields)
            case Language.French =>
              withYear(s"${dayAndMonth(fromFields)} - ${dayAndMonth(toFields)}", fromFields)
          }
        else if (fromFields.dayOfMonth != toFields.dayOfMonth)
          language match {
            case Language.English =>
              withYear(s"${dayAndMonth(fromFields)}-${toFields.dayOfMonthString}", fromFields)
            case Language.French =>
              withYear(
                s"${DateTimeFields.frenchDay(fromFields.dayOfMonth)}-${dayAndMonth(toFields)}",
                fromFields
              )
          }
        else
          withYear(dayAndMonth(fromFields), fromFields)
      } else {
        val fromString = fromFields.yyyymmddString
        val toString = toFields.yyyymmddString

        if (fromString == toString) fromString else s"$fromString-$toString"
      }
    }

    /** As much of yyyy-mm-dd as is known, e.g. "2026-11" (valid in an HTML datetime attribute). */
    def isoString: String = {
      val fields = DateTimeFields(readablePartial)
      Seq(
        fields.year.map(y => f"$y%04d"),
        fields.month.map(m => f"$m%02d"),
        fields.dayOfMonth.map(d => f"$d%02d")
      ).takeWhile(_.isDefined).flatten.mkString("-")
    }

    /** E.g. "Nov 4" or "Nov 4, 2026", in French "4 nov." or "4 nov. 2026"; only the known parts of
      * the date are included.
      */
    def shortString(withYear: Boolean)(implicit language: Language): String = {
      val fields = DateTimeFields(readablePartial)
      val monthAndDay =
        fields.month.map { month =>
          val name = DateTimeFields.shortMonth(month, language)
          language match {
            case Language.English => name + fields.dayOfMonth.fold("")(day => s" $day")
            case Language.French  =>
              fields.dayOfMonth.fold("")(day => s"${DateTimeFields.frenchDay(Some(day))} ") + name
          }
        }
      val year = fields.year.filter(_ => withYear || monthAndDay.isEmpty).map(_.toString)

      (monthAndDay.toSeq ++ year.toSeq).mkString(if (language == Language.French) " " else ", ")
    }

    def year: Option[Int] =
      Try(readablePartial.get(DateTimeFieldType.year())).toOption

    def emptyDate: Boolean =
      readablePartial.size() == 0

    def futureDate: Boolean = {
      val now = new LocalDate

      val fieldsToCompare = List(
        DateTimeFieldType.year(),
        DateTimeFieldType.monthOfYear(),
        DateTimeFieldType.dayOfMonth()
      )

      def nowBefore(fieldsLeftToCompare: List[DateTimeFieldType]): Boolean =
        fieldsLeftToCompare match {
          case Nil =>
            // All fields equal
            false
          case field :: rest =>
            Try(readablePartial.get(field)) match {
              case Success(value) =>
                val nowValue = now.get(field)

                if (nowValue < value) {
                  true
                } else if (nowValue > value) {
                  false
                } else {
                  nowBefore(rest)
                }
              case Failure(_) =>
                // No more field available for comparison => consider the date as future (in that case, unknown/undetermined)
                true
            }
        }

      nowBefore(fieldsToCompare)
    }
  }
}

case class DateTimeFields(valuesByType: Map[DateTimeFieldType, Int]) {
  def year: Option[Int] =
    valuesByType.get(DateTimeFieldType.year())

  def month: Option[Int] =
    valuesByType.get(DateTimeFieldType.monthOfYear())

  def dayOfMonth: Option[Int] =
    valuesByType.get(DateTimeFieldType.dayOfMonth())

  def yyyymmddValuesAllDefined: Boolean =
    year.isDefined && month.isDefined && dayOfMonth.isDefined

  def yearString: String =
    year.fold("?")(_.toString)

  def paddedYearString: String =
    year.fold("????")(y => f"$y%04d")

  def monthString: String =
    month.fold("?")(_.toString)

  def paddedMonthString: String =
    month.fold("??")(m => f"$m%02d")

  def dayOfMonthString: String =
    dayOfMonth.fold("?")(_.toString)

  def paddedDayOfMonthString: String =
    dayOfMonth.fold("??")(d => f"$d%02d")

  def yyyymmddString: String =
    s"$paddedYearString-$paddedMonthString-$paddedDayOfMonthString"

  def monthString(language: Language): String =
    month.fold("?")(m => DateTimeFields.symbols(language).getMonths.apply(m - 1))
}

object DateTimeFields {
  private val symbols: Map[Language, DateFormatSymbols] =
    Language.values.map(language => language -> new DateFormatSymbols(language.locale)).toMap

  /** "Nov", in French "nov."; `month` from 1 to 12. */
  def shortMonth(month: Int, language: Language): String =
    symbols(language).getShortMonths.apply(month - 1)

  /** The first day of the month is "1er" in French. */
  def frenchDay(day: Option[Int]): String =
    day.fold("?")(d => if (d == 1) "1er" else d.toString)

  def apply(readablePartial: ReadablePartial): DateTimeFields =
    DateTimeFields(Map((for {
      fieldIndex <- 0 until readablePartial.size
      dateTimeFieldType = readablePartial.getFieldType(fieldIndex)
      dateTimeFieldValue = readablePartial.getValue(fieldIndex)
    } yield dateTimeFieldType -> dateTimeFieldValue)*))
}
