import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { runInNewContext } from 'node:vm'

const source = readFileSync('web/app.js', 'utf8')

test('cards use the normalized topic, post and video routes', () => {
  const app = {}
  runInNewContext(source, app)
  const topics = app.shapeResponse('/topics', { data: { items: [
    { title: '春天 & 夏天', slug: 'spring/fall', video_count: 8 }
  ] } })
  const html = app.gridHtml(topics.list)
  assert.match(html, /href="topics.html\?slug=spring%2Ffall"/)
  assert.match(html, /春天 &amp; 夏天/)
  assert.match(html, /8 部/)
  assert.equal(app.cardLink('post_13'), 'chigua.html?post=13')
  assert.equal(app.cardLink('14'), 'play.html?id=14&ep=1')
})

test('a slow previous filter cannot replace the new results or their pagination', async () => {
  const app = {}
  runInNewContext(source, app)
  const grid = {
    replaceChildren() { this.html = '' },
    insertAdjacentHTML(_, html) { this.html += html },
    get childElementCount() { return this.html.match(/class="card"/g)?.length || 0 },
    setAttribute() { this.busy = true },
    removeAttribute() { this.busy = false }
  }
  const more = { firstChild: {} }
  const elements = { '#grid': grid, '#status': {}, '#load-more': more }
  app.document = { querySelector: selector => elements[selector] }
  const slow = Promise.withResolvers()
  const pages = []
  const reload = app.createCatalog(page => {
    pages.push(page)
    if (pages.length === 1) return slow.promise
    return { list: [{ vod_id: page, vod_name: '新结果' }], pagecount: 2, page }
  }, { auto: false })

  const previous = reload()
  await reload()
  slow.resolve({ list: [{ vod_id: 3, vod_name: '旧结果' }] })
  await previous
  assert.equal(grid.busy, false)
  assert.match(grid.html, /新结果/)
  assert.doesNotMatch(grid.html, /旧结果/)
  await more.firstChild.onclick()
  assert.deepEqual(pages, [1, 1, 2])
  assert.equal(grid.childElementCount, 2)
  assert.equal(more.textContent, '已加载全部内容')
})
