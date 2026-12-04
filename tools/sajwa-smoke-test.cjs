const { chromium } = require('playwright');

// Fail fast instead of allowing a stuck browser interaction to consume the full runner timeout.
const smokeWatchdog = setTimeout(() => { console.error('SAJWA smoke test exceeded 180 seconds; aborting with a diagnostic timeout.'); process.exit(1); }, 180000);

(async () => {
  console.log('[smoke] launching browser');
  const browser = await chromium.launch({ headless: true });
  console.log('[smoke] browser launched');
  const page = await browser.newPage({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 1 });
  page.setDefaultTimeout(15000);
  page.setDefaultNavigationTimeout(15000);
  const pageErrors = [];
  page.on('pageerror', error => { pageErrors.push(error.stack || error.message); console.error('[pageerror]', error.stack || error.message); });
  page.on('console', msg => { if (msg.type() === 'error') console.error('[browser-console]', msg.text()); });
  console.log('[smoke] opening app');
  await page.goto('http://127.0.0.1:4173/index.html', { waitUntil: 'domcontentloaded' });
  console.log('[smoke] app loaded');

  // Language changes now require confirmation and a full WebView restart.
  // Exercise the real prompt flow rather than changing the DOM language directly.
  async function selectLanguage(language) {
    console.log('[smoke] selectLanguage start:', language);
    const current = await page.evaluate(() => localStorage.getItem('sajwa-lang') || 'en');
    await page.locator('#lang').selectOption(language);
    console.log('[smoke] language selected:', language, 'previous:', current);
    if (language === current) return;
    const dialog = page.locator('#sajwaLanguageRestartPrompt');
    await dialog.waitFor({ state: 'visible', timeout: 3000 });
    console.log('[smoke] language prompt visible:', language);
    const labels = { en: 'Yes, restart', bn: 'হ্যাঁ, রিস্টার্ট করুন', ar: 'نعم، أعد التشغيل' };
    // Simulate the Android bridge so the real confirmation handler can be
    // asserted without racing a browser navigation against localStorage.
    await page.evaluate(() => {
      window.__sajwaRestartRequested = false;
      window.SajwaNative = { restartApp: () => { window.__sajwaRestartRequested = true; } };
    });
    await dialog.getByRole('button', { name: labels[language] }).evaluate(button => button.click());
    console.log('[smoke] language Yes clicked:', language);
    await page.waitForFunction(
      expected => localStorage.getItem('sajwa-lang') === expected && window.__sajwaRestartRequested === true,
      language,
      { timeout: 5000 }
    );
    console.log('[smoke] waiting for simulated restart:', language);
    await page.reload({ waitUntil: 'domcontentloaded', timeout: 10000 });
    console.log('[smoke] page reloaded after language:', language);
    await page.evaluate(() => dismissIntro());
    console.log('[smoke] intro dismissed after language:', language);
    const restored = await page.evaluate(() => ({
      language: localStorage.getItem('sajwa-lang'),
      selector: document.getElementById('lang')?.value
    }));
    if (restored.language !== language || restored.selector !== language) {
      throw new Error('Language was not restored after confirmed restart: ' + JSON.stringify(restored));
    }
  }

  console.log('[smoke] initial page ready; testing cancel prompt');
  // "No" must cancel the change and retain the previously selected language.
  await page.locator('#lang').selectOption('bn');
  const cancelDialog = page.locator('#sajwaLanguageRestartPrompt');
  await cancelDialog.waitFor({ state: 'visible', timeout: 3000 });
  const cancelCopy = await cancelDialog.innerText();
  if (!cancelCopy.includes('রিস্টার্ট') || !cancelCopy.includes('হ্যাঁ')) {
    throw new Error('Bengali restart confirmation copy is missing: ' + cancelCopy);
  }
  await cancelDialog.getByRole('button', { name: 'না' }).click();
  const cancelled = await page.evaluate(() => ({
    language: localStorage.getItem('sajwa-lang'),
    selector: document.getElementById('lang')?.value
  }));
  if (cancelled.language !== 'en' || cancelled.selector !== 'en') {
    throw new Error('Cancelling language change did not retain previous language: ' + JSON.stringify(cancelled));
  }
  await page.waitForTimeout(2400);

  const introState = await page.locator('#appIntro').evaluate(el => ({
    opacity: getComputedStyle(el).opacity,
    visibility: getComputedStyle(el).visibility,
    pointerEvents: getComputedStyle(el).pointerEvents
  }));
  if (introState.visibility !== 'hidden' && Number(introState.opacity) > 0.05) {
    throw new Error('Intro overlay is still covering the app: ' + JSON.stringify(introState));
  }

  console.log('[smoke] cancel prompt passed; testing routes');
  const views = ['quran','prayer','qibla','dua','tasbeeh','tracker','hadith','learn','hajj','calendar','ramadan','settings'];
  for (const view of views) {
    await page.evaluate(() => window.openView('home'));
    const card = page.locator(`.feature[onclick*="openView('${view}')"]`).first();
    await card.click({ timeout: 7000 });
    const state = await page.locator('#' + view + 'View').evaluate(el => ({
      active: el.classList.contains('active'),
      hidden: el.hidden,
      display: getComputedStyle(el).display,
      rect: el.getBoundingClientRect().toJSON(),
      ariaHidden: el.getAttribute('aria-hidden')
    }));
    if (!state.active || state.hidden || state.display === 'none' || state.rect.height < 1 || state.ariaHidden === 'true') {
      throw new Error('Navigation target is not visibly rendered for ' + view + ': ' + JSON.stringify(state));
    }
    const visibleViews = await page.locator('.view').evaluateAll(els => els.filter(el => {
      const s = getComputedStyle(el);
      return s.display !== 'none' && !el.hidden && el.getBoundingClientRect().height > 0;
    }).map(el => el.id));
    if (visibleViews.length !== 1 || visibleViews[0] !== view + 'View') {
      throw new Error('Multiple or incorrect views visible after ' + view + ': ' + JSON.stringify(visibleViews));
    }
    const lastError = await page.evaluate(() => window.__sajwaLastError || '');
    if (lastError) throw new Error('View initialization error in ' + view + ': ' + lastError);
  }

  console.log('[smoke] routes passed; testing language and theme');
  console.log('[smoke] theme click starting');
  await page.locator('#theme').click();
  console.log('[smoke] theme click complete');
  await selectLanguage('bn');
  console.log('[smoke] first language change complete');
  await page.waitForTimeout(100);
  await selectLanguage('en');
  console.log('[smoke] second language change complete');
  await page.waitForTimeout(100);


  console.log('[smoke] language/theme basic checks passed; focused regressions');
  // Focused regression checks for the reported language, Quran theme and prayer issues.
  await page.evaluate(() => { localStorage.setItem('sajwa-theme','royal'); applySajwaTheme('royal'); setTheme(true); });
  await selectLanguage('bn');
  await page.evaluate(() => window.openView('quran'));
  await page.waitForTimeout(250);
  const quranBn = await page.evaluate(() => ({
    notice: document.querySelector('#quranView .notice')?.textContent || '',
    translationOptions: Array.from(document.querySelectorAll('#translation option')).map(o => ({value:o.value,label:o.textContent.trim()})),
    mushafMode: document.getElementById('mushafModeBtn'),
    theme: getComputedStyle(document.querySelector('#quranView .readingpanel')).backgroundColor,
    royal: document.body.dataset.theme
  }));
  const expectedQuranOrder = ['bn.bengali','bn.pronunciation','en.sahih','en.transliteration'];
  if (!quranBn.notice.includes('আরবি পাঠ ও অনুবাদ') || JSON.stringify(quranBn.translationOptions.map(o=>o.value)) !== JSON.stringify(expectedQuranOrder) || quranBn.mushafMode) {
    throw new Error('Quran Bengali translation order / removed Mushaf regression: ' + JSON.stringify(quranBn));
  }
  if (quranBn.royal !== 'royal') throw new Error('Royal theme was not retained on Quran view.');
  await selectLanguage('en');
  await page.waitForTimeout(100);
  const quranEn = await page.evaluate(() => ({
    notice: document.querySelector('#quranView .notice')?.textContent || '',
    translationOptions: Array.from(document.querySelectorAll('#translation option')).map(o => ({value:o.value,label:o.textContent.trim()})),
    mushafMode: document.getElementById('mushafModeBtn')
  }));
  if (!quranEn.notice.includes('Quran text and translations') || JSON.stringify(quranEn.translationOptions.map(o=>o.value)) !== JSON.stringify(expectedQuranOrder) || quranEn.mushafMode) {
    throw new Error('Quran English translation order / removed Mushaf regression: ' + JSON.stringify(quranEn));
  }

  console.log('[smoke] Quran checks passed; Qibla checks');
  // Qibla language must be driven by the single language controller, without
  // wrappers or delayed callbacks that can restore stale text.
  await page.evaluate(() => window.openView('qibla'));
  await selectLanguage('bn');
  let qiblaBn = await page.evaluate(() => ({
    title: document.querySelector('#qiblaView .viewtop h2')?.textContent,
    bearing: document.getElementById('qiblaBearingLabel')?.textContent,
    heading: document.getElementById('phoneHeadingLabel')?.textContent,
    start: document.getElementById('startCompassBtn')?.textContent
  }));
  if (qiblaBn.title !== 'কিবলা কম্পাস' || qiblaBn.bearing !== 'কিবলার দিক' || qiblaBn.heading !== 'ফোনের দিক' || qiblaBn.start !== 'কম্পাস চালু করুন') {
    throw new Error('Qibla Bengali localization regression: ' + JSON.stringify(qiblaBn));
  }
  await selectLanguage('ar');
  const qiblaAr = await page.evaluate(() => ({
    title: document.querySelector('#qiblaView .viewtop h2')?.textContent,
    bearing: document.getElementById('qiblaBearingLabel')?.textContent,
    start: document.getElementById('startCompassBtn')?.textContent,
    direction: document.documentElement.dir
  }));
  if (qiblaAr.title !== 'بوصلة القبلة' || qiblaAr.bearing !== 'اتجاه القبلة' || qiblaAr.start !== 'تشغيل البوصلة' || qiblaAr.direction !== 'rtl') {
    throw new Error('Qibla Arabic localization regression: ' + JSON.stringify(qiblaAr));
  }
  // Rapid language taps must leave every Qibla label in the final selected language.
  for (const lang of ['bn','en','ar','bn','en']) {
    // Every selection must go through the confirmation prompt and simulated
    // WebView restart; raw selectOption() only opens the prompt and is cancelled
    // by the next selection, so it cannot represent a confirmed language change.
    await selectLanguage(lang);
  }
  const qiblaFinal = await page.evaluate(() => ({
    title: document.querySelector('#qiblaView .viewtop h2')?.textContent,
    bearing: document.getElementById('qiblaBearingLabel')?.textContent,
    start: document.getElementById('startCompassBtn')?.textContent,
    language: localStorage.getItem('sajwa-lang')
  }));
  if (qiblaFinal.title !== 'Qibla Compass' || qiblaFinal.bearing !== 'Qibla bearing' || qiblaFinal.start !== 'Start compass' || qiblaFinal.language !== 'en') {
    throw new Error('Rapid Qibla language switch regression: ' + JSON.stringify(qiblaFinal));
  }

  console.log('[smoke] Qibla checks passed; Adhan toggle checks');
  // Return to the home view before testing the home-only Adhan control.
  // The preceding navigation loop intentionally ends on Settings.
  await page.evaluate(() => window.openView('home'));
  await page.locator('#homeAdhanToggle').waitFor({ state: 'visible', timeout: 5000 });

  // Adhan control must use selected theme tokens. Normalize to OFF first so
  // the test is independent of persisted user settings from earlier sessions.
  await page.evaluate(() => {
    localStorage.setItem('sajwa-theme','royal');
    applySajwaTheme('royal');
    localStorage.setItem('sajwa-adhan-enabled','0');
    const setting = document.getElementById('adhanEnabled');
    if (setting) setting.checked = false;
    syncHomeAdhanToggle();
  });
  // Theme tokens also transition; wait for the selected theme to settle before
  // taking the OFF baseline so it is compared against the same rendered theme.
  await page.waitForTimeout(300);
  const adhanButton = page.locator('#homeAdhanToggle');
  const adhanOffBefore = await adhanButton.evaluate(el => {
    const s = getComputedStyle(el);
    return {backgroundColor:s.backgroundColor,backgroundImage:s.backgroundImage,pressed:el.getAttribute('aria-pressed')};
  });
  await adhanButton.click();
  // The button intentionally animates its background for 220ms. Read the
  // computed state after that transition settles, not mid-frame.
  await page.waitForTimeout(300);
  const adhanOn = await adhanButton.evaluate(el => {
    const s = getComputedStyle(el);
    return {backgroundColor:s.backgroundColor,backgroundImage:s.backgroundImage,pressed:el.getAttribute('aria-pressed')};
  });
  await adhanButton.click();
  await page.waitForTimeout(300);
  const adhanOffAfter = await adhanButton.evaluate(el => {
    const s = getComputedStyle(el);
    return {backgroundColor:s.backgroundColor,backgroundImage:s.backgroundImage,pressed:el.getAttribute('aria-pressed')};
  });
  if (adhanOffBefore.pressed !== 'false' || adhanOn.pressed !== 'true' ||
      adhanOffAfter.pressed !== 'false' ||
      !adhanOn.backgroundImage.includes('linear-gradient') ||
      adhanOffAfter.backgroundImage !== adhanOffBefore.backgroundImage ||
      adhanOffAfter.backgroundColor !== adhanOffBefore.backgroundColor) {
    throw new Error('Adhan theme toggle state regression: ' + JSON.stringify({adhanOffBefore,adhanOn,adhanOffAfter}));
  }

  console.log('[smoke] Adhan checks passed; persistence and diagnostics');
  // Persisted language must be restored on a fresh WebView page load.
  await selectLanguage('bn');
  await page.reload({waitUntil:'domcontentloaded'});
  await page.waitForTimeout(350);
  const reloadState = await page.evaluate(() => ({
    language: localStorage.getItem('sajwa-lang'),
    selector: document.getElementById('lang')?.value,
    title: document.querySelector('#qiblaView .viewtop h2')?.textContent
  }));
  if (reloadState.language !== 'bn' || reloadState.selector !== 'bn') {
    throw new Error('Language persistence after reload regression: ' + JSON.stringify(reloadState));
  }

  // Diagnostics must render useful output even when the native bridge is unavailable in browser tests.
  await page.evaluate(() => showDiagnostics());
  const diagnostics = await page.locator('#diagnosticsOutput').innerText();
  if (!diagnostics.includes('"js": "running"') || !diagnostics.includes('"android": "Bridge missing"')) {
    throw new Error('Diagnostics output regression: ' + diagnostics);
  }


  console.log('[smoke] diagnostics passed; Hadith and learning checks');
  await page.evaluate(() => window.openView('hadith'));
  await page.waitForTimeout(100);
  const hadithNotice = await page.locator('#hadithNotice').innerText();
  if (!hadithNotice.includes('fawazahmed0/hadith-api') || !/offline fallback|offline|অফলাইন|غير متصل/i.test(hadithNotice)) {
    throw new Error('Hadith source/offline notice regression: ' + hadithNotice);
  }
  const hadithBookCount = await page.locator('#hadithBooks .book').count();
  if (hadithBookCount !== 6) throw new Error('Hadith library must show six collections, found ' + hadithBookCount);
  // Mock the three-edition API response so matching, translation switching and
  // IndexedDB offline fallback are tested deterministically without external network.
  await page.route('**/editions/**', async route => {
    const url = route.request().url();
    const lang = url.includes('/ara-') ? 'ar' : url.includes('/ben-') ? 'bn' : 'en';
    const payload = { hadiths: [{ hadithnumber: 1, text: lang === 'ar' ? 'إِنَّمَا الْأَعْمَالُ بِالنِّيَّاتِ' : lang === 'bn' ? 'নিশ্চয়ই সকল কাজ নিয়তের ওপর নির্ভরশীল।' : 'Actions are judged by intentions.', grades: [{ grade: 'Sahih' }], reference: { book: 1, hadith: 1 } }] };
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(payload) });
  });
  await page.evaluate(() => openHadithBook(0));
  await page.locator('#hadithResults article').first().waitFor({ state: 'visible', timeout: 5000 });
  const hadithArabic = await page.locator('#hadithResults .ayah-ar').first().innerText();
  const hadithTranslation = await page.locator('#hadithResults .ayah-tr').first().innerText().catch(() => '');
  if (!hadithArabic.includes('إِنَّمَا') || !hadithTranslation.includes('নিশ্চয়ই')) {
    throw new Error('Hadith Arabic/Bengali edition pairing regression: ' + JSON.stringify({hadithArabic,hadithTranslation}));
  }
  const hadithLanguageSelector = page.locator("#hadithTranslationLanguage");
  await hadithLanguageSelector.waitFor({ state: "visible", timeout: 5000 });
  await hadithLanguageSelector.selectOption("en");
  await page.waitForFunction(() => document.querySelector('#hadithResults .ayah-en')?.textContent.includes('Actions are judged'));
  await page.evaluate(() => closeHadithBook());

  await page.evaluate(() => window.openView('learn'));
  await page.evaluate(() => showLearnTab('daily'));
  await page.waitForTimeout(100);
  await selectLanguage('en');
  await page.evaluate(() => showLearnTab('daily'));
  const learnSource = await page.locator('#learnContent .learn-source').first().innerText();
  if (!learnSource.startsWith('Source:') || !learnSource.includes('Sahih al-Bukhari')) {
    throw new Error('Daily dua English source/reference regression: ' + learnSource);
  }

  // Confirm Bengali first (this simulates a real WebView restart). Native
  // Android sends prayer data again after the restarted page is ready, so seed
  // the browser test fixture only after the reload rather than before it.
  await selectLanguage('bn');
  await page.evaluate(() => {
    prayerData = { times: [
      {name:'Fajr',time:'05:23 AM'}, {name:'Sunrise',time:'06:42 AM'},
      {name:'Dhuhr',time:'12:10 PM'}, {name:'Asr',time:'03:12 PM'},
      {name:'Maghrib',time:'05:32 PM'}, {name:'Isha',time:'06:50 PM'}
    ]};
    window.prayerData = prayerData;
    renderPrayerDashboard();
  });
  const prayerCards = await page.locator('#prayerGrid .prayer-cell').count();
  const prayerLabels = await page.locator('#prayerGrid .prayer-cell-name').allTextContents();
  if (prayerCards !== 6 || prayerLabels.some(x => !x.trim())) {
    throw new Error('Prayer schedule must render six named cards: ' + JSON.stringify({prayerCards,prayerLabels}));
  }
  const prayerBn = await page.locator('#prayerGrid .prayer-cell-name').allTextContents();
  if (prayerBn[0] !== 'ফজর' || prayerBn[4] !== 'মাগরিব') {
    throw new Error('Prayer schedule Bengali labels regression: ' + JSON.stringify(prayerBn));
  }

  if (pageErrors.length) throw new Error('Browser runtime errors:\\n' + pageErrors.join('\\n---\\n'));
  console.log('SAJWA smoke test passed: intro, 12 visibly exclusive feature routes, theme and language controls.');
  clearTimeout(smokeWatchdog);
  await browser.close();
})().catch(error => {
  clearTimeout(smokeWatchdog);
  console.error(error);
  process.exit(1);
});
