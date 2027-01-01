(function () {
  "use strict";

  // Header scroll border
  var header = document.getElementById("site-header");
  function updateHeader() {
    if (!header) return;
    header.classList.toggle("scrolled", window.scrollY > 12);
  }
  window.addEventListener("scroll", updateHeader, { passive: true });
  updateHeader();

  // Theme toggle
  var themeToggle = document.getElementById("theme-toggle");
  if (themeToggle) {
    themeToggle.addEventListener("click", function () {
      var current = document.documentElement.getAttribute("data-theme");
      var next = current === "dark" ? "light" : "dark";
      document.documentElement.setAttribute("data-theme", next);
      try {
        localStorage.setItem("cj-theme", next);
      } catch (e) {}
    });
  }

  // Copy SHA-256
  var copyBtn = document.getElementById("copy-sha256");
  var shaValue = document.getElementById("sha256-value");
  if (copyBtn && shaValue) {
    copyBtn.addEventListener("click", function () {
      var text = shaValue.textContent.trim();
      function onCopied() {
        copyBtn.textContent = "Copied";
        copyBtn.classList.add("copied");
        window.setTimeout(function () {
          copyBtn.textContent = "Copy";
          copyBtn.classList.remove("copied");
        }, 1800);
      }
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(onCopied).catch(function () {
          fallbackCopy(text, onCopied);
        });
      } else {
        fallbackCopy(text, onCopied);
      }
    });
  }

  function fallbackCopy(text, cb) {
    var area = document.createElement("textarea");
    area.value = text;
    area.setAttribute("readonly", "");
    area.style.position = "fixed";
    area.style.opacity = "0";
    document.body.appendChild(area);
    area.select();
    try {
      document.execCommand("copy");
      cb();
    } catch (e) {}
    document.body.removeChild(area);
  }

  // Screenshot category filters
  var filterButtons = Array.prototype.slice.call(document.querySelectorAll(".filter-btn"));
  var galleryCards = Array.prototype.slice.call(document.querySelectorAll(".shot-card"));

  filterButtons.forEach(function (btn) {
    btn.addEventListener("click", function () {
      var target = btn.getAttribute("data-filter");
      filterButtons.forEach(function (b) {
        b.classList.toggle("active", b === btn);
      });
      galleryCards.forEach(function (card) {
        var match = target === "all" || card.getAttribute("data-category") === target;
        card.classList.toggle("hidden", !match);
      });
    });
  });

  // Lightbox viewer
  var lightbox = document.getElementById("lightbox");
  var lbImg = document.getElementById("lightbox-img");
  var lbCaption = document.getElementById("lightbox-caption");
  var lbClose = document.getElementById("lightbox-close");
  var lbPrev = document.getElementById("lightbox-prev");
  var lbNext = document.getElementById("lightbox-next");
  var currentItems = [];
  var currentIndex = 0;

  function getGalleryTriggers() {
    return Array.prototype.slice.call(document.querySelectorAll(".shot-card:not(.hidden)"));
  }

  function showLightboxAt(index) {
    if (!currentItems.length) return;
    currentIndex = (index + currentItems.length) % currentItems.length;
    var el = currentItems[currentIndex];
    var src = el.getAttribute("data-lightbox-src");
    var caption = el.getAttribute("data-lightbox-caption") || "";
    lbImg.src = src;
    lbImg.alt = caption;
    lbCaption.textContent = caption;
    var showNav = currentItems.length > 1;
    lbPrev.style.display = showNav ? "inline-flex" : "none";
    lbNext.style.display = showNav ? "inline-flex" : "none";
  }

  function openLightbox(trigger, isGalleryCard) {
    if (!lightbox || !lbImg) return;
    currentItems = isGalleryCard ? getGalleryTriggers() : [trigger];
    var idx = currentItems.indexOf(trigger);
    showLightboxAt(idx >= 0 ? idx : 0);
    lightbox.classList.add("open");
    lightbox.setAttribute("aria-hidden", "false");
    document.body.style.overflow = "hidden";
    lbClose.focus();
  }

  function closeLightbox() {
    if (!lightbox) return;
    lightbox.classList.remove("open");
    lightbox.setAttribute("aria-hidden", "true");
    document.body.style.overflow = "";
    lbImg.src = "";
  }

  Array.prototype.slice.call(document.querySelectorAll("[data-lightbox-src]")).forEach(function (el) {
    var isGalleryCard = el.classList.contains("shot-card");
    el.addEventListener("click", function () {
      openLightbox(el, isGalleryCard);
    });
    el.addEventListener("keydown", function (e) {
      if (e.key === "Enter" || e.key === " ") {
        e.preventDefault();
        openLightbox(el, isGalleryCard);
      }
    });
  });

  if (lbClose) lbClose.addEventListener("click", closeLightbox);
  if (lbPrev) lbPrev.addEventListener("click", function () { showLightboxAt(currentIndex - 1); });
  if (lbNext) lbNext.addEventListener("click", function () { showLightboxAt(currentIndex + 1); });

  if (lightbox) {
    lightbox.addEventListener("click", function (e) {
      if (e.target === lightbox) closeLightbox();
    });
  }

  document.addEventListener("keydown", function (e) {
    if (!lightbox || !lightbox.classList.contains("open")) return;
    if (e.key === "Escape") closeLightbox();
    if (e.key === "ArrowLeft" && currentItems.length > 1) showLightboxAt(currentIndex - 1);
    if (e.key === "ArrowRight" && currentItems.length > 1) showLightboxAt(currentIndex + 1);
  });

  // Subtle scroll reveal
  var reveals = Array.prototype.slice.call(document.querySelectorAll(".reveal"));
  if ("IntersectionObserver" in window && !window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
    var observer = new IntersectionObserver(
      function (entries) {
        entries.forEach(function (entry) {
          if (entry.isIntersecting) {
            entry.target.classList.add("visible");
            observer.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.04, rootMargin: "0px 0px -20px 0px" }
    );
    reveals.forEach(function (el) {
      observer.observe(el);
    });
  } else {
    reveals.forEach(function (el) {
      el.classList.add("visible");
    });
  }

  // Live release metadata (version, size, SHA-256, VirusTotal report)
  var RELEASE_API = "https://api.github.com/repos/zerovyken/ComicJunction/releases/latest";
  var CACHE_KEY = "cj-latest-release-v1";
  var CACHE_TTL_MS = 10 * 60 * 1000;

  function formatMb(bytes) {
    if (!bytes || bytes <= 0) return "";
    return (bytes / (1024 * 1024)).toFixed(2) + " MB";
  }

  function isSafeHttpsUrl(url, prefix) {
    return typeof url === "string" && url.indexOf(prefix) === 0;
  }

  function applyRelease(data) {
    if (!data || typeof data !== "object") return;
    var tag = typeof data.tag_name === "string" ? data.tag_name.trim() : "";
    var body = typeof data.body === "string" ? data.body : "";
    var assets = Array.isArray(data.assets) ? data.assets : [];
    var apk = null;
    for (var i = 0; i < assets.length; i++) {
      if (assets[i] && typeof assets[i].name === "string" && /\.apk$/i.test(assets[i].name)) {
        apk = assets[i];
        break;
      }
    }

    var dlUrl = apk && isSafeHttpsUrl(apk.browser_download_url, "https://github.com/zerovyken/ComicJunction/")
      ? apk.browser_download_url
      : (isSafeHttpsUrl(data.html_url, "https://github.com/zerovyken/ComicJunction/") ? data.html_url : "");

    if (dlUrl) {
      var navBtn = document.getElementById("nav-download-btn");
      var heroBtn = document.getElementById("hero-download-btn");
      if (navBtn) navBtn.href = dlUrl;
      if (heroBtn) {
        heroBtn.href = dlUrl;
        if (tag) heroBtn.textContent = "Download " + tag + " APK";
      }
    }

    if (apk) {
      var sizeText = formatMb(apk.size);
      var heroSize = document.getElementById("hero-size-meta");
      var installSize = document.getElementById("install-apk-size");
      var installName = document.getElementById("install-apk-name");
      var checksumLabel = document.getElementById("checksum-label");
      if (sizeText && heroSize) heroSize.textContent = sizeText;
      if (sizeText && installSize) installSize.textContent = "(" + sizeText + ")";
      if (apk.name && installName) installName.textContent = apk.name;
      if (apk.name && checksumLabel) checksumLabel.textContent = "SHA-256 (" + apk.name + ")";
    }

    var sha = "";
    if (apk && typeof apk.digest === "string" && /^sha256:[0-9a-f]{64}$/i.test(apk.digest)) {
      sha = apk.digest.slice(7).toLowerCase();
    } else {
      var shaMatch = body.match(/SHA-256[^`\n]*`([0-9a-f]{64})`/i);
      if (shaMatch) sha = shaMatch[1].toLowerCase();
    }

    if (sha) {
      var shaEl = document.getElementById("sha256-value");
      if (shaEl) shaEl.textContent = sha;
    }

    var vtMatch = body.match(/\*\*(\d+)\s*\/\s*(\d+)\*\*\s*detections/i);
    var vtUrlMatch = body.match(/https:\/\/www\.virustotal\.com\/gui\/file\/([0-9a-f]{64})/i);
    var vtUrl = vtUrlMatch ? vtUrlMatch[0] : (sha ? "https://www.virustotal.com/gui/file/" + sha : "");

    if (vtMatch) {
      var scoreText = vtMatch[1] + " / " + vtMatch[2];
      var heroVt = document.getElementById("hero-vt-meta");
      var vtBadge = document.getElementById("vt-badge");
      if (heroVt) heroVt.textContent = scoreText;
      if (vtBadge) vtBadge.textContent = "VirusTotal " + scoreText;
    }

    if (vtUrl && isSafeHttpsUrl(vtUrl, "https://www.virustotal.com/gui/file/")) {
      var badgeLink = document.getElementById("vt-badge");
      var liveLink = document.getElementById("vt-report-link");
      if (badgeLink && badgeLink.tagName === "A") badgeLink.href = vtUrl;
      if (liveLink) {
        liveLink.href = vtUrl;
        liveLink.classList.remove("hidden");
      }
    }
  }

  function loadLatestRelease() {
    try {
      var raw = sessionStorage.getItem(CACHE_KEY);
      if (raw) {
        var cached = JSON.parse(raw);
        if (cached && cached.ts && Date.now() - cached.ts < CACHE_TTL_MS && cached.data) {
          applyRelease(cached.data);
          return;
        }
      }
    } catch (e) {}

    if (typeof window.fetch !== "function") return;
    window.fetch(RELEASE_API, { headers: { Accept: "application/vnd.github+json" } })
      .then(function (res) {
        if (!res.ok) return null;
        return res.json();
      })
      .then(function (data) {
        if (!data) return;
        applyRelease(data);
        try {
          sessionStorage.setItem(CACHE_KEY, JSON.stringify({ ts: Date.now(), data: data }));
        } catch (e) {}
      })
      .catch(function () {});
  }

  loadLatestRelease();
})();
