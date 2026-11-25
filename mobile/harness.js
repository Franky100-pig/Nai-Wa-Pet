/* 手机悬浮窗的"世界"模拟器
   —— 这段逻辑接下来会 1:1 翻成 Kotlin，Android 那边用同一个状态机移动窗口。
   渲染层本身不知道自己在哪，只负责演：idle / walk / fall。 */
(() => {
  const petEl = document.getElementById('pet');
  const ASPECT = 260 / 200;      // 渲染层 viewBox 的高宽比
  const SPEED_K = 0.6;           // 每秒走几个"身位"
  const GRAVITY = 2400;

  let world = { L: 0, T: 0, R: 0, B: 0 };
  let w = 0, h = 0;              // 未旋转时的尺寸（原子窗口）
  let ratio = 0.28;              // 宽度占屏幕比例
  let edge = 'floor';            // floor | right | left
  let state = 'idle';            // idle | walk | fall
  let cx = 0, cy = 0;            // 视觉中心
  let dir = 1;
  let vy = 0;
  let timer = 1400;
  let last = 0;
  let mode = 'climb';        // climb 贴边爬 | float 自由漂
  let vx = 0, vy2 = 0;
  let drift = 0;

  function drive(msg) {
    try { petEl.contentWindow.postMessage(msg, '*'); } catch { /* 还没加载完 */ }
  }

  function measure() {
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    // 模拟状态栏 / 手势条的安全区
    world = { L: 4, T: 54, R: vw - 4, B: vh - 34 };
    w = Math.round(vw * ratio);
    h = Math.round(w * ASPECT);
    petEl.style.width = w + 'px';
    petEl.style.height = h + 'px';

    if (edge === 'floor') {
      cx = Math.min(Math.max(cx, world.L + w / 2), world.R - w / 2);
      cy = world.B - h / 2;
    } else if (edge === 'right') {
      cx = world.R - h / 2;
      cy = Math.min(cy, world.B - w / 2);
    } else {
      cx = world.L + h / 2;
      cy = Math.min(cy, world.B - w / 2);
    }
    place();
  }

  function place() {
    const rot = edge === 'right' ? -90 : edge === 'left' ? 90 : 0;
    // 旋转是绕中心转的，所以 left/top 只跟中心有关
    petEl.style.left = (cx - w / 2) + 'px';
    petEl.style.top = (cy - h / 2) + 'px';
    petEl.style.transform = 'rotate(' + rot + 'deg)';
    drive({ mode: state === 'fall' ? 'fall' : (state === 'walk' ? 'walk' : 'idle'), facing: dir });
  }

  function toWall(side) {
    edge = side;
    state = 'walk';
    cx = side === 'right' ? world.R - h / 2 : world.L + h / 2;
    cy = world.B - w / 2;
  }

  function corner(side) {
    if (Math.random() < 0.62) toWall(side);
    else { dir *= -1; state = 'walk'; }
  }

  function stepFloat(dt) {
    const speed = w * 0.38;
    drift -= dt;
    if (drift <= 0) {
      drift = 1.6 + Math.random() * 2.4;
      const a = Math.random() * Math.PI * 2;
      vx = Math.cos(a);
      vy2 = Math.sin(a) * 0.55;          // 竖向慢一点，别像弹珠
    }
    cx += vx * speed * dt;
    cy += vy2 * speed * dt;

    const minX = world.L + w / 2, maxX = world.R - w / 2;
    const minY = world.T + h / 2, maxY = world.B - h / 2;
    if (cx < minX) { cx = minX; vx = Math.abs(vx); }
    if (cx > maxX) { cx = maxX; vx = -Math.abs(vx); }
    if (cy < minY) { cy = minY; vy2 = Math.abs(vy2); }
    if (cy > maxY) { cy = maxY; vy2 = -Math.abs(vy2); }

    state = 'walk';
    place();
  }

  function step(dt) {
    if (mode === 'float') { stepFloat(dt); return; }
    const speed = w * SPEED_K;

    if (state === 'idle') {
      timer -= dt * 1000;
      if (timer <= 0) {
        state = 'walk';
        if (edge === 'floor' && Math.random() < 0.5) dir *= -1;
      }
    } else if (state === 'walk') {
      if (edge === 'floor') {
        cx += dir * speed * dt;
        if (cx <= world.L + w / 2) { cx = world.L + w / 2; corner('left'); }
        else if (cx >= world.R - w / 2) { cx = world.R - w / 2; corner('right'); }
      } else {
        cy -= speed * dt;                       // 沿墙往上爬
        if (cy <= world.T + w / 2) {            // 爬到顶就掉下来
          cy = world.T + w / 2;
          state = 'fall';
          vy = 0;
        }
      }
    } else if (state === 'fall') {
      vy += GRAVITY * dt;
      cy += vy * dt;
      if (cy >= world.B - h / 2) {
        cy = world.B - h / 2;
        vy = 0;
        edge = 'floor';
        state = 'idle';
        timer = 1800 + Math.random() * 2600;
        dir = Math.random() < 0.5 ? 1 : -1;
        drive({ action: 'land', impact: 0.65 });
      }
    }
    place();
  }

  function loop(t) {
    const dt = Math.min(0.05, (t - last) / 1000) || 0.016;
    last = t;
    step(dt);
    requestAnimationFrame(loop);
  }

  document.querySelectorAll('#modes button').forEach((b) => {
    b.addEventListener('click', () => {
      document.querySelectorAll('#modes button').forEach((x) => x.classList.remove('on'));
      b.classList.add('on');
      mode = b.dataset.m;
      if (mode === 'float') { state = 'walk'; }
      else { edge = 'floor'; state = 'idle'; timer = 600; cy = world.B - h / 2; }
      place();
    });
  });

  document.querySelectorAll('#sizes button').forEach((b) => {
    b.addEventListener('click', () => {
      document.querySelectorAll('#sizes button').forEach((x) => x.classList.remove('on'));
      b.classList.add('on');
      ratio = Number(b.dataset.r);
      measure();
    });
  });

  window.addEventListener('resize', measure);
  window.addEventListener('orientationchange', () => setTimeout(measure, 250));

  // 调试/截图用：能在控制台里读状态、强制爬墙
  window.__petSim = () => ({ edge, state, cx: Math.round(cx), cy: Math.round(cy), w, h, mode });
  window.__forceWall = (side) => toWall(side);

  measure();
  cx = world.R - w / 2 - 20;
  cy = world.B - h / 2;
  place();
  requestAnimationFrame((t) => { last = t; loop(t); });
})();
