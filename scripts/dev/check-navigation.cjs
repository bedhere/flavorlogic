/* Verify document identity, data isolation and event cleanup in the local test workspace. */
const {chromium} = require('playwright');
const assert = require('node:assert/strict');
const base = 'http://127.0.0.1:18080/flavorlogic';
const admin = process.env.FL_LOCAL_BROWSER_ADMIN;
const phone = process.argv.includes('--mobile');
assert.equal(process.env.FLAVORLOGIC_TEST_DB, 'flavorlogic_structure_check_20261014');
assert.match(admin || '', /^st_a_\d+$/);

(async function () {
  const browser = await chromium.launch({channel:process.env.FL_CHROME_CHANNEL || 'chrome'});
  const page = await browser.newPage({viewport:phone ? {width:390,height:844} : {width:1366,height:820}});
  const errors = [], times = [];
  page.setDefaultTimeout(6500);
  page.on('pageerror', e => errors.push(e.message));
  page.on('response', res => { if (res.status() >= 400 && res.status() !== 401 && !res.url().includes('favicon.ico')) errors.push(res.status()+' '+res.url().split('?')[0]); });
  page.on('console', m => { if (m.type() === 'error' && !m.text().includes('Failed to load resource')) errors.push(m.text()); });
  const link = suffix => page.locator('.side-nav [href$="'+suffix+'"]');
  const retained = async () => assert.ok(await page.evaluate(() => window.originalSidebar === document.querySelector('.app-sidebar')), 'full reload on '+page.url());
  async function readyModal() {
    await page.waitForSelector('.modal.show');
    await page.locator('.modal.show').evaluate(el =>
      Promise.all(el.getAnimations({subtree:true}).map(animation => animation.finished.catch(() => {}))));
  }
  async function openMenu() {
    if (phone && !await page.locator('.app-sidebar').isVisible()) await page.locator('[data-action="menu"]').click();
  }
  async function visit(suffix, target) {
    await openMenu();
    const elem = link(suffix);
    await elem.scrollIntoViewIfNeeded();
    await page.evaluate(() => { window.navStart = performance.now(); });
    await elem.click();
    await page.waitForURL(url => url.pathname.endsWith(suffix) && !url.hash && !url.search);
    await retained();
    await page.waitForSelector('.app-main h1');
    const elapsed = Math.round(await page.evaluate(() => performance.now()-window.navStart));
    times.push(elapsed);
    assert.equal(await page.locator('.side-nav .active').count(),1,'current nav '+suffix);
    assert.equal(await elem.getAttribute('aria-current'),'page',suffix);
    if (phone) assert.equal(await page.locator('.app-sidebar').isVisible(),false);
    if (target) await page.waitForSelector(target);
    console.log(suffix,elapsed+'ms');
  }
  try {
    await page.goto(base+'/');
    const introQuestion='每 100 克柠檬汁含多少糖？';
    await page.fill('#landingQuestion',introQuestion);
    await page.click('#landingAsk button[type="submit"]');
    await page.waitForSelector('#loginForm');
    assert.equal(new URL(page.url()).searchParams.get('redirect'),'/modules/assistant/assistant.html?draft=1');
    await page.fill('#username',admin);
    await page.fill('#password','Structure@123');
    await page.click('#loginBtn');
    await page.waitForSelector('#aiWorkspace textarea');
    assert.equal(await page.inputValue('#aiWorkspace textarea'),introQuestion);
    assert.equal(await page.locator('.rd-turn').count(),0);
    assert.equal(await page.evaluate(()=>sessionStorage.getItem('fl-question-draft')),null);
    await page.evaluate(() => { window.originalSidebar=document.querySelector('.app-sidebar'); });
    await visit('dashboard.html','#dashAssistant');
    await visit('assistant.html','.rd-composer');
    await visit('recipes.html','#pageBody .panel');
    await visit('recipe-generate.html');
    await visit('recipe-edit.html','#saveRunBtn');
    await visit('analysis-run.html','#submitBtn');
    await visit('analysis-history.html');
    await visit('reference.html','#referenceTerm');
    await page.click('a[href="#links"]');
    await page.waitForSelector('#links');
    await page.check('#onlyMissing');
    const spec = page.locator('#matchList [data-spec]').first();
    await spec.waitFor();
    const material = Number(await spec.getAttribute('data-spec'));
    await spec.click();
    await page.fill('#product','隔离测试 · 原料样品');
    await page.fill('#specification','SPEC-LOCAL-V01');
    await page.fill('#issuedOn','2021-09-01');
    await page.fill('#spec-kcal','0');
    await page.fill('#spec-sodiumMg','8.25');
    await page.fill('#specNote','仅限本地界面测试');
    await page.click('#specForm [type="submit"]');
    await readyModal();
    await page.click('.modal.show [data-role="ok"]');
    await page.waitForSelector('#specPanel .panel-body > p:has-text("SPEC-LOCAL-V01")');
    assert.match(await page.locator('#specPanel .panel-body > dl').innerText(),/8\.25/);
    await page.click('.spec-log > summary');
    await page.waitForSelector('#specEvents details');
    assert.match(await page.locator('#specEvents').innerText(),/SPEC-LOCAL-V01/);
    await page.click('.spec-edit > summary');
    await page.fill('#specNote','恢复未匹配状态');
    await page.click('#unlinkSpec');
    await readyModal();
    await page.click('.modal.show [data-role="ok"]');
    await page.waitForSelector('#specPanel .panel-body > p:has-text("暂无营养参考")');
    assert.equal(Number(await spec.getAttribute('data-spec')),material);
    await page.click('#closeSpec');
    await visit('/modules/article/articles.html');
    await visit('knowledge-search.html');
    await visit('guide.html','#sugarRange');
    await page.focus('#sugarRange');
    await page.keyboard.press('ArrowLeft');
    await page.click('#guideStart');
    await page.waitForSelector('#saveRunBtn');
    assert.match(page.url(),/example=55/);
    assert.match(await page.inputValue('#recipeName'),/柠檬饮/);
    await retained();
    await page.goBack();
    await page.waitForSelector('#sugarRange');
    await page.goForward();
    await page.waitForSelector('#saveRunBtn');
    await retained();
    await visit('profile.html');
    await visit('users.html');
    await visit('/admin/article/articles.html','#articleCreateBtn');
    await page.click('#articleCreateBtn');
    await page.waitForSelector('#articleModal.show');
    await readyModal();
    await page.locator('#articleModal [data-bs-dismiss]').first().click();
    await page.waitForSelector('.modal-open',{state:'detached'});
    await visit('knowledge/knowledge.html');
    await visit('evidence.html');
    await visit('ingredients.html','#ingredientCreateBtn');
    assert.equal(await page.locator('#articleModal').count(),0);
    await page.click('#ingredientCreateBtn');
    await page.waitForSelector('#ingredientModal.show');
    await readyModal();
    await page.locator('#ingredientModal [data-bs-dismiss]').first().click();
    await page.waitForSelector('.modal-open',{state:'detached'});
    await visit('tasks.html');
    await visit('dashboard.html','#dashAssistant');
    // A delayed page must never replace a newer view, even if its AJAX fails later.
    const stall = '**/api/ingredients?*';
    await page.route(stall, async r => {
      await new Promise(resolve => setTimeout(resolve,500));
      await r.continue().catch(() => {});
    });
    const request = page.waitForRequest(stall);
    await visit('recipe-edit.html');
    await request;
    await visit('assistant.html','.rd-composer');
    await page.waitForTimeout(650);
    await page.unroute(stall);
    assert.equal(await page.locator('#saveRunBtn,.toast.error').count(),0);
    await page.evaluate(() => {
      ['users.html','recipes.html','dashboard.html'].forEach(s => document.querySelector('.side-nav [href$="'+s+'"]').click());
    });
    await page.waitForSelector('#dashAssistant');
    await retained();
    await visit('reference.html');
    await page.click('a[href="#collection"]');
    await page.waitForSelector('#collectForm');
    await visit('assistant.html');
    await page.goBack();
    await page.waitForSelector('#collectForm');
    await retained();
    assert.equal(await page.locator('.app-main').count(),1);
    await page.reload();
    await page.waitForSelector('#collectForm');
    assert.equal(await page.locator('.app-sidebar').count(),1);
    assert.deepEqual(errors,[]);
    console.log('PASS:',times.length,'navigations, median',times.sort((a,b)=>a-b)[Math.floor(times.length/2)]+'ms, history, modals, query, race and refresh');
  } catch(e) {
    console.log('Stopped at',page.url(),errors);
    throw e;
  } finally { await browser.close(); }
})().catch(e=>{console.error(e);process.exitCode=1;});
