// olivier.bruchez.name: list filtering and statistics charts. No dependencies besides Chart.js on the
// statistics page.

(function () {
  "use strict";

  // ---------- List filter ----------

  function setUpListFilter() {
    var input = document.getElementById("list-filter");
    if (!input) return;

    // Our own button to empty the field: Safari on iOS does not show the native one of search fields
    var field = document.createElement("span");
    field.className = "filter-field";
    input.parentNode.insertBefore(field, input);
    field.appendChild(input);
    var clear = document.createElement("button");
    clear.type = "button";
    clear.className = "filter-clear";
    // The texts come from the page, which has them in its language
    clear.setAttribute("aria-label", input.dataset.clearLabel || "Clear the filter");
    clear.textContent = "\u00d7";
    clear.hidden = true;
    field.appendChild(clear);
    clear.addEventListener("click", function () {
      input.value = "";
      input.dispatchEvent(new Event("input", { bubbles: true }));
      input.focus();
    });
    input.addEventListener("input", function () {
      clear.hidden = input.value === "";
    });

    var groups = Array.prototype.map.call(document.querySelectorAll(".year-group"), function (group) {
      return {
        element: group,
        count: group.querySelector("[data-count]"),
        // Entries of a list, or posts of the blog (with their labels)
        entries: Array.prototype.map.call(
          group.querySelectorAll(".entry, .dated-list li"),
          function (entry) {
            return {
              element: entry,
              text: normalize(entry.textContent),
              labels: (entry.dataset.labels || "").split("|")
            };
          }
        )
      };
    });

    var total = document.querySelector("[data-total]");
    var initialTotal = total ? total.textContent : "";
    // "since 1988": the year of the oldest entry shown
    var since = document.querySelector("[data-since]");
    var initialSince = since ? since.textContent : "";
    var empty = document.querySelector(".list-empty");
    var yearLinks = document.querySelectorAll(".year-nav a");

    // A label of the blog, chosen in the bar under the filter or next to a post: /blog?label=music
    var parameters = new URLSearchParams(window.location.search);
    var label = parameters.get("label");
    setUpLabels(label);

    function apply() {
      var words = normalize(input.value).split(" ").filter(Boolean);
      var shownTotal = 0;
      var shownGroups = {};
      var shownYears = [];

      groups.forEach(function (group) {
        var shown = 0;

        group.entries.forEach(function (entry) {
          var matches =
            (!label || entry.labels.indexOf(label) >= 0) &&
            words.every(function (word) {
              return entry.text.indexOf(word) >= 0;
            });
          entry.element.hidden = !matches;
          if (matches) shown++;
        });

        group.element.hidden = shown === 0;
        shownGroups[group.element.id] = shown > 0;

        // "Next" items (currently reading, upcoming...) are not part of the totals
        if (group.count) {
          group.count.textContent = shown;
          shownTotal += shown;
          if (shown > 0 && /^\d+$/.test(group.element.id)) shownYears.push(Number(group.element.id));
        }
      });

      if (total) total.textContent = words.length || label ? shownTotal : initialTotal;
      if (since) {
        since.textContent =
          (words.length || label) && shownYears.length ? Math.min.apply(null, shownYears) : initialSince;
      }
      if (empty) empty.hidden = groups.some(function (group) { return !group.element.hidden; });

      Array.prototype.forEach.call(yearLinks, function (link) {
        link.hidden = !shownGroups[decodeURIComponent(link.hash.slice(1))];
      });
    }

    var pending = null;
    input.addEventListener("input", function () {
      if (pending) cancelAnimationFrame(pending);
      pending = requestAnimationFrame(apply);
    });

    // A link can come with a filter: /blog?q=music
    var query = parameters.get("q");
    if (query) {
      input.value = query;
      clear.hidden = false;
    }
    if (query || label) apply();
  }

  // The chosen label is marked wherever it appears, and choosing it again shows all the posts
  function setUpLabels(label) {
    var bar = document.querySelector(".label-bar");
    if (!bar) return;

    var more = bar.querySelector(".label-more");
    function showAll() {
      bar.classList.add("label-bar-all");
      if (more) more.hidden = true;
    }
    if (more) more.addEventListener("click", showAll);

    Array.prototype.forEach.call(document.querySelectorAll(".label[data-label]"), function (link) {
      if (link.dataset.label !== label) return;
      link.setAttribute("aria-current", "true");
      link.href = window.location.pathname;
      if (link.classList.contains("label-extra")) showAll();
    });
  }

  // Lower case, without accents, single spaces: "Béjart  Ballet" matches "bejart ballet".
  // The page shows curly apostrophes, ellipses and the quotation marks of each language, a keyboard
  // types straight ones: the same here.
  function normalize(text) {
    return text
      .toLowerCase()
      .replace(/[\u2018\u2019]/g, "'")
      .replace(/\u2026/g, "...")
      .replace(/\u00ab\s*|\s*\u00bb|[\u201c\u201d]/g, '"')
      .normalize("NFD")
      .replace(/[̀-ͯ]/g, "")
      .replace(/\s+/g, " ")
      .trim();
  }

  // ---------- Charts ----------

  var charts = [];

  function cssVariable(name) {
    return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
  }

  function withAlpha(hex, alpha) {
    var value = parseInt(hex.slice(1), 16);
    return "rgba(" + (value >> 16) + ", " + ((value >> 8) & 255) + ", " + (value & 255) + ", " + alpha + ")";
  }

  function drawCharts() {
    if (typeof Chart === "undefined") return;

    charts.forEach(function (chart) { chart.destroy(); });
    charts = [];

    var accent = cssVariable("--accent");
    var ink = cssVariable("--ink");
    var muted = cssVariable("--muted");
    var rule = cssVariable("--rule");
    var paper = cssVariable("--paper");

    Chart.defaults.font.family = cssVariable("--sans");
    Chart.defaults.font.size = 12;
    Chart.defaults.color = muted;
    Chart.defaults.animation = false;

    Array.prototype.forEach.call(document.querySelectorAll("canvas.chart"), function (canvas) {
      var labels = JSON.parse(canvas.dataset.labels);
      var series = JSON.parse(canvas.dataset.series);
      var isRange = canvas.dataset.kind === "range";

      var scales = {
        x: {
          grid: { display: false },
          border: { color: rule },
          ticks: { maxRotation: 0, autoSkip: true, autoSkipPadding: 12 }
        },
        y: {
          beginAtZero: true,
          grid: { color: rule },
          border: { display: false },
          ticks: { precision: 0, maxTicksLimit: 6 }
        }
      };

      var tooltip = {
        backgroundColor: ink,
        titleColor: paper,
        bodyColor: paper,
        padding: 10,
        cornerRadius: 4,
        displayColors: false
      };

      var config;

      if (isRange) {
        // Yearly average as a line, lowest-to-highest as a band behind it
        scales.y.max = 5;
        scales.y.ticks.precision = undefined;

        config = {
          type: "line",
          data: {
            labels: labels,
            datasets: [
              {
                label: series[0].name,
                data: series[0].values,
                borderColor: accent,
                backgroundColor: accent,
                borderWidth: 2,
                pointRadius: labels.length > 1 ? 0 : 4,
                pointHoverRadius: 5,
                pointHitRadius: 16,
                tension: 0.25
              },
              {
                label: series[1].name,
                data: series[1].values,
                borderWidth: 0,
                pointRadius: 0,
                pointHitRadius: 0,
                fill: "+1",
                backgroundColor: withAlpha(accent, 0.16),
                tension: 0.25
              },
              {
                label: series[2].name,
                data: series[2].values,
                borderWidth: 0,
                pointRadius: 0,
                pointHitRadius: 0,
                tension: 0.25
              }
            ]
          },
          options: {
            maintainAspectRatio: false,
            interaction: { mode: "index", intersect: false },
            scales: scales,
            plugins: {
              legend: {
                position: "bottom",
                align: "start",
                labels: {
                  boxWidth: 14,
                  boxHeight: 8,
                  filter: function (item) { return item.datasetIndex < 2; },
                  generateLabels: function (chart) {
                    var items = Chart.defaults.plugins.legend.labels.generateLabels(chart);
                    items[0].fillStyle = accent;
                    items[0].strokeStyle = accent;
                    items[1].text = canvas.dataset.rangeLabel || "Lowest to highest";
                    items[1].lineWidth = 0;
                    return items;
                  }
                },
                onClick: function () {}
              },
              tooltip: Object.assign({}, tooltip, {
                callbacks: {
                  label: function (context) {
                    return context.dataset.label + ": " + Math.round(context.parsed.y * 100) / 100;
                  }
                }
              })
            }
          }
        };
      } else {
        config = {
          type: "bar",
          data: {
            labels: labels,
            datasets: [
              {
                label: series[0].name,
                data: series[0].values,
                backgroundColor: accent,
                hoverBackgroundColor: ink,
                borderRadius: { topLeft: 3, topRight: 3 },
                categoryPercentage: 0.8,
                barPercentage: 0.85,
                maxBarThickness: 28
              }
            ]
          },
          options: {
            maintainAspectRatio: false,
            interaction: { mode: "index", intersect: false },
            scales: scales,
            plugins: { legend: { display: false }, tooltip: tooltip }
          }
        };
      }

      charts.push(new Chart(canvas, config));
    });
  }

  // The sticky bar of sections (statistics) takes one line or several, depending on the screen: its
  // height goes to the style sheet, which keeps the titles of the sections clear of it. On large
  // screens the bar is a rail on the right and covers nothing.
  function setUpStickyNav() {
    var nav = document.querySelector(".page-nav-sticky");
    if (!nav || !window.matchMedia) return;

    var rail = window.matchMedia("(min-width: 1200px)");

    function measure() {
      if (rail.matches) document.documentElement.style.removeProperty("--page-nav-height");
      else document.documentElement.style.setProperty("--page-nav-height", nav.offsetHeight + "px");
    }

    measure();
    window.addEventListener("resize", measure);
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(measure);
  }

  // Theme switch of the sidebar: follow the system ("auto", the default), or force light or dark.
  // The stored choice is applied early by theme.js; here we only handle the buttons.
  function setUpThemeSwitch() {
    var box = document.querySelector(".theme-switch");
    if (!box) return;

    var buttons = box.querySelectorAll("button");

    function show(choice) {
      buttons.forEach(function (button) {
        button.setAttribute("aria-pressed", button.dataset.themeChoice === choice);
      });
    }

    buttons.forEach(function (button) {
      button.addEventListener("click", function () {
        var choice = button.dataset.themeChoice;
        if (choice === "auto") delete document.documentElement.dataset.theme;
        else document.documentElement.dataset.theme = choice;
        try {
          if (choice === "auto") localStorage.removeItem("theme");
          else localStorage.setItem("theme", choice);
        } catch (e) {
          // No storage: the choice only lasts for this page
        }
        show(choice);
        drawCharts();
        reloadComments();
      });
    });

    show(document.documentElement.dataset.theme || "auto");
    box.hidden = false;
  }

  // A cover whose file is missing is replaced by the same placeholder as entries without cover
  function replaceBrokenCovers() {
    function replace(image) {
      var placeholder = document.createElement("span");
      placeholder.className = "entry-cover entry-cover-none";
      placeholder.setAttribute("aria-hidden", "true");
      placeholder.innerHTML =
        '<svg class="list-icon" viewBox="0 0 24 24"><use href="#list-icon"/></svg>';
      image.replaceWith(placeholder);
    }

    document.addEventListener(
      "error",
      function (event) {
        if (event.target.matches && event.target.matches("img.entry-cover")) replace(event.target);
      },
      true
    );

    document.querySelectorAll("img.entry-cover").forEach(function (image) {
      if (image.complete && image.naturalWidth === 0) replace(image);
    });
  }

  // A playlist: an audio element followed by a list of links to audio files. A click on a track plays
  // it in the player, and the next one follows when it ends. Without this script the links still work.
  function setUpPlaylists() {
    document.querySelectorAll(".playlist").forEach(function (playlist) {
      var audio = playlist.querySelector("audio");
      var links = Array.prototype.slice.call(playlist.querySelectorAll("ol a"));
      if (!audio || links.length === 0) return;

      function select(index, play) {
        links.forEach(function (link, i) {
          link.parentNode.classList.toggle("playing", i === index);
        });
        audio.src = links[index].href;
        if (play) audio.play();
      }

      links.forEach(function (link, index) {
        link.addEventListener("click", function (event) {
          event.preventDefault();
          select(index, true);
        });
      });

      audio.addEventListener("ended", function () {
        var next =
          links.findIndex(function (link) {
            return link.parentNode.classList.contains("playing");
          }) + 1;
        if (next < links.length) select(next, true);
      });

      select(0, false);
    });
  }

  // Comments (Disqus) are loaded only when asked for: nothing is sent to Disqus before that.
  // Disqus picks light or dark text when it loads, from the colours of the page: after a change of theme
  // it has to load again, or its text keeps the colours of the previous one
  function reloadComments() {
    if (window.DISQUS && window.disqus_config) {
      window.DISQUS.reset({ reload: true, config: window.disqus_config });
    }
  }

  function setUpComments() {
    var comments = document.getElementById("comments");
    var button = comments && comments.querySelector(".comments-show");
    if (!button) return;

    var loaded = false;

    function load() {
      if (loaded) return;
      loaded = true;
      button.remove();
      window.disqus_config = function () {
        this.page.url = comments.dataset.url;
        this.page.title = comments.dataset.title;
      };
      var script = document.createElement("script");
      script.src = "https://" + encodeURIComponent(comments.dataset.shortname) + ".disqus.com/embed.js";
      script.setAttribute("data-timestamp", String(Date.now()));
      document.head.appendChild(script);
    }

    button.addEventListener("click", load);
    // A link to a comment or to the comments opens them directly
    if (/^#(comment|disqus_thread)/.test(window.location.hash)) load();

    // Otherwise they load by themselves when the reader gets near the end of the post
    if ("IntersectionObserver" in window) {
      var observer = new IntersectionObserver(
        function (entries) {
          if (entries.some(function (entry) { return entry.isIntersecting; })) {
            observer.disconnect();
            load();
          }
        },
        { rootMargin: "800px 0px" }
      );
      observer.observe(comments);
    }
  }

  // ---------- Language ----------

  // The link to the other language leads to the same place in the page (#2026, ?label=music)
  function setUpLanguageSwitch() {
    var link = document.querySelector(".language-switch a");
    if (!link) return;
    link.addEventListener("click", function () {
      link.href = link.pathname + location.search + location.hash;
    });
  }

  document.addEventListener("DOMContentLoaded", function () {
    setUpLanguageSwitch();
    replaceBrokenCovers();
    setUpComments();
    setUpPlaylists();
    setUpListFilter();
    setUpStickyNav();
    setUpThemeSwitch();
    drawCharts();

    // Charts take their colours from the page, so follow light/dark changes
    if (window.matchMedia) {
      window.matchMedia("(prefers-color-scheme: dark)").addEventListener("change", function () {
        drawCharts();
        reloadComments();
      });
    }
  });
})();
