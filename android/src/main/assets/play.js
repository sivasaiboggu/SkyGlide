// A controller for the public site, with no native bindings. Read the live
// DOM on each turn. Never write to a board, score, storage or game object.
(() => {
  if (window !== top || window.__skyController || location.protocol !== 'https:') return
  const game = location.hostname === 'gabrielecirulli.github.io' && location.pathname === '/2048/'
  const youtube = ['www.youtube.com','m.youtube.com'].includes(location.hostname)
  const search = youtube && location.pathname === '/results'
  const video = youtube && location.pathname === '/watch'
  if (!game && !search && !video) return
  window.__skyController = true

  let stopped = false, timer, badge, turns = 0, last = '', unchanged = 0, lastKey = 0
  const started = Date.now()
  const current = location.href
  function stop(message) {
    if (stopped) return
    stopped = true
    clearTimeout(timer)
    if (badge) {
      badge.textContent = message
      badge.onclick = () => badge.remove()
      setTimeout(() => badge.remove(), 4500)
    }
  }
  function mount() {
    if (stopped || !document.body || badge) return
    badge = document.createElement('button')
    badge.style.cssText = 'position:fixed;z-index:2147483647;bottom:18px;left:50%;transform:translateX(-50%);background:#102644;color:white;border-radius:32px;border:1px solid #77d4ff;padding:12px 18px;font:600 14px system-ui;white-space:nowrap;box-shadow:0 5px 22px #0003'
    badge.textContent = 'SkyGlide · Stop'
    badge.onclick = () => stop('Stopped')
    document.body.appendChild(badge)
  }
  for (const name of ['keydown','pointerdown','touchstart','wheel']) {
    addEventListener(name, e => { if (e.isTrusted) stop('Your turn') }, true)
  }
  addEventListener('pagehide', () => stop('Stopped'))
  addEventListener('blur', e => { if (e.target === window) stop('Paused · focus changed') })
  document.addEventListener('visibilitychange', () => { if (document.hidden) stop('Paused') })
  addEventListener('skyglide-stop', () => stop('Stopped'))

  // Favour keeping the largest tile near the bottom left. Rank legal
  // directions by gaps and possible adjacent pairs, without simulating play.
  function choose(board) {
    const options = [40,37,39,38].map((key, rank) => {
      let legal = false, points = [6,5,0,-8][rank]
      for (let i=0; i<4; ++i) {
        let gap = false, previous = 0
        for (let j=0; j<4; ++j) {
          const n = board[[12+i-4*j,4*i+j,4*i+3-j,i+4*j][rank]]
          if (!n) { gap = true; continue }
          if (gap || n === previous) legal = true
          if (n === previous) points += 2 + Math.log2(n)
          previous = n
        }
      }
      return { key, points: legal ? points - (key === lastKey ? 1 : 0) : -Infinity }
    })
    return options.sort((a,b) => b.points-a.points)[0]
  }
  function tick() {
    if (stopped || document.hidden || location.href !== current) return stop('Stopped')
    mount()
    const elapsed = Date.now()-started
    if (!game) {
      if (elapsed > 16000) return stop('Choose a video to play')
      if (search) {
        for (const a of document.querySelectorAll('ytd-video-renderer a[href*="/watch?"], ytm-video-with-context-renderer a[href*="/watch?"], ytm-compact-video-renderer a[href*="/watch?"], ytm-media-item a[href*="/watch?"]')) {
          if (a.closest('ytd-ad-slot-renderer,ytm-ad-slot-renderer,[hidden]') || !a.getClientRects().length) continue
          const url = new URL(a.href)
          const id = url.searchParams.get('v')
          if (url.origin !== location.origin || url.pathname !== '/watch' || !/^[\w-]{11}$/.test(id)) continue
          stop('Opening video')
          return location.replace('/watch?v='+id)
        }
      } else {
        const player = document.querySelector('video')
        if (player && player.readyState >= 1) {
          if (!player.paused) return stop('Playing')
          player.play().then(() => stop('Playing'), () => stop('Tap the player to start'))
          return
        }
      }
      timer = setTimeout(tick,250)
      return
    }
    const score = document.querySelector('.score-container')?.firstChild?.textContent?.trim()
    const tiles = document.querySelectorAll('.tile-container > .tile')
    if (!/^\d+$/.test(score || '') || tiles.length < 2) {
      if (elapsed > 12000) return stop('Could not read this board')
      timer = setTimeout(tick,250)
      return
    }
    const board = Array(16).fill(0)
    for (const tile of tiles) {
      const pos = tile.className.match(/\btile-position-([1-4])-([1-4])\b/)
      const value = Number(tile.textContent)
      if (!pos || !Number.isInteger(value) || value<2 || value>131072 || (value & (value-1))) return stop('Board changed')
      const i = 4*(pos[2]-1)+Number(pos[1])-1
      // The original site can retain pre-merge tiles under their result.
      board[i] = Math.max(board[i],value)
    }
    const tileGoal = location.hash === '#tile128'
    const reached = tileGoal ? Math.max(...board) >= 128 : +score >= 300
    const label = 'Score '+score+' · '+turns+(turns===1?' move':' moves')+(tileGoal?' · Tile '+Math.max(...board):'')
    if (reached || turns >= 150 || elapsed > 90000 || document.querySelector('.game-message.game-over,.game-message.game-won')) return stop(label)
    if (board.join() === last) {
      if (++unchanged > 6) return stop('Move unverified · '+label)
      timer = setTimeout(tick,180)
      return
    }
    unchanged = 0
    last = board.join()
    const action = choose(board)
    if (!Number.isFinite(action.points)) return stop(label)
    if (badge) badge.textContent = 'SkyGlide · '+label+' · Stop'
    lastKey = action.key
    ++turns
    const event = new KeyboardEvent('keydown',{bubbles:true,cancelable:true,keyCode:lastKey,which:lastKey})
    document.dispatchEvent(event)
    timer = setTimeout(tick,320)
  }
  timer = setTimeout(tick,350)
})()
