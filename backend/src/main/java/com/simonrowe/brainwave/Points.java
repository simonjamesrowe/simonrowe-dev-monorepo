package com.simonrowe.brainwave;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/** The points ledger and the weekly league added up from it. */
@Service
public class Points {

  static final int FIRST_GO = 10;
  static final int SECOND_LOOK = 5;
  static final int SHINY = 20;
  /** Playing on is always allowed; earning stops here, so nobody wins by never going to bed. */
  static final int DAILY_LIMIT = 150;
  /** How many past weeks the winners' shelf shows. */
  private static final int SHELF_WEEKS = 6;

  private final MongoTemplate mongo;
  private final Clock clock;

  public Points(final BrainwaveMongo mongo, final Clock clock) {
    this.mongo = mongo.template();
    this.clock = clock;
  }

  /** One child's place in the league. */
  public record LeagueRow(String childId, String nickname, String mascot, int year, int points,
      int days) {
  }

  /** A finished week's best. More than one name when they finished level. */
  public record Winner(String week, List<String> nicknames, List<String> mascots, int points) {
  }

  /** What is left of today's points, taking no more than was asked for. */
  int allowed(final String childId, final int wanted) {
    return Math.clamp(DAILY_LIMIT - today(childId), 0, wanted);
  }

  int today(final String childId) {
    return total(Criteria.where("childId").is(childId)
        .and("day").is(SchoolDay.today(clock).toString()));
  }

  int thisWeek(final String childId) {
    return total(Criteria.where("childId").is(childId).and("week").is(week()));
  }

  /** The child's highest earlier week, so they can also race themselves. */
  int bestWeek(final String childId) {
    return entries(Criteria.where("childId").is(childId).and("week").lt(week())).stream()
        .collect(Collectors.groupingBy(PointsEntry::week,
            Collectors.summingInt(PointsEntry::points)))
        .values().stream().max(Comparator.naturalOrder()).orElse(0);
  }

  /** Adds a line. The id is what earned it, so sending the same answer twice pays once. */
  void add(final String id, final Child child, final int points, final String reason) {
    if (points <= 0) {
      return;
    }
    final LocalDate day = SchoolDay.today(clock);
    try {
      mongo.insert(new PointsEntry(id, child.familyId(), child.id(), points, reason,
          day.toString(), SchoolDay.weekOf(day).toString(), clock.instant()));
    } catch (DuplicateKeyException paidAlready) {
      // Expected when an answer is sent again after a dropped connection.
    }
  }

  /** This week's league, most points first and in name order when level. */
  List<LeagueRow> league(final List<Child> children) {
    final List<LeagueRow> rows = new ArrayList<>();
    for (final Child child : children) {
      final List<PointsEntry> entries =
          entries(Criteria.where("childId").is(child.id()).and("week").is(week()));
      rows.add(new LeagueRow(child.id(), child.nickname(), child.mascot(), child.year(),
          entries.stream().mapToInt(PointsEntry::points).sum(),
          (int) entries.stream().map(PointsEntry::day).distinct().count()));
    }
    rows.sort(Comparator.comparingInt(LeagueRow::points).reversed()
        .thenComparing(LeagueRow::nickname));
    return rows;
  }

  /** Who won each recent week, newest first. */
  List<Winner> winners(final List<Child> children) {
    final Map<String, Child> byId =
        children.stream().collect(Collectors.toMap(Child::id, child -> child));
    final String from = SchoolDay.weekOf(SchoolDay.today(clock)).minusWeeks(SHELF_WEEKS)
        .toString();
    final Map<String, Map<String, Integer>> weeks = entries(Criteria.where("childId")
        .in(byId.keySet()).and("week").gte(from).lt(week())).stream()
        .collect(Collectors.groupingBy(PointsEntry::week, TreeMap::new, Collectors.groupingBy(
            PointsEntry::childId, TreeMap::new, Collectors.summingInt(PointsEntry::points))));
    final List<Winner> winners = new ArrayList<>();
    weeks.forEach((week, totals) -> {
      final int best = totals.values().stream().mapToInt(Integer::intValue).max().orElse(0);
      final List<Child> won = totals.entrySet().stream()
          .filter(entry -> entry.getValue() == best).map(entry -> byId.get(entry.getKey()))
          .toList();
      winners.addFirst(new Winner(week, won.stream().map(Child::nickname).toList(),
          won.stream().map(Child::mascot).toList(), best));
    });
    return winners;
  }

  private String week() {
    return SchoolDay.weekOf(SchoolDay.today(clock)).toString();
  }

  private int total(final Criteria criteria) {
    return entries(criteria).stream().mapToInt(PointsEntry::points).sum();
  }

  private List<PointsEntry> entries(final Criteria criteria) {
    return mongo.find(Query.query(criteria), PointsEntry.class);
  }
}
