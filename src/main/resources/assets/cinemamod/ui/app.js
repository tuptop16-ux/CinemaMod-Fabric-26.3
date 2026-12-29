/* ==========================================================================
   CinemaMod Deck 26.3 — App Controller & Java<->JS Bridge
   Contract: #16 (window.__cinemaOpen, __cinemaPush, __cinemaHide, cinemaQuery)
   ========================================================================== */
(() => {
  'use strict';

  const ROUTES = ['queue', 'settings', 'theme', 'history'];
  const ROUTE_META = {
    queue: 'STAGE 01 // QUEUE',
    settings: 'STAGE 02 // CONFIG',
    theme: 'STAGE 03 // STUDIO',
    history: 'STAGE 04 // ARCHIVE'
  };

  const I18N = {
    ko_kr: {
      tab_queue: '대기열',
      tab_settings: '설정',
      tab_theme: 'UI 꾸미기',
      tab_history: '시청 기록',
      btn_browser: '브라우저',
      queue_heading: '대기 목록',
      queue_add: '영상 추가',
      total_prefix: '총 ',
      now_playing: '재생 중',
      paused: '일시정지',
      owner: '내 요청',
      by_prefix: '요청: ',
      owner_hint: '내 요청곡만 시간 이동/일시정지 가능',
      replay: '처음',
      skip: '스킵',
      play_label: '재생',
      pause_label: '정지',
      reload_video: '영상 새로고침',
      reload_video_tip: '현재 스크린 영상 강제 재로딩',
      state_loading: '로딩 중',
      state_buffering: '버퍼링',
      state_recovering: '자동 복구 중',
      state_suspended: '백그라운드',
      state_error: '오류',
      close_label: '닫기',
      delete_label: '삭제',
      vote_up: '추천',
      vote_down: '비추천',
      tip_drag_header: '드래그하여 창 위치 이동',
      tip_browser: '영상 요청 브라우저 열기',
      tip_mute: '음소거 전환',
      tip_sync: '스크린 동기화 상태',
      tip_update: '클릭하여 업데이트',
      tip_open_release: '릴리스 페이지 열기',
      update_downloading: '다운로드',
      update_verifying: '검증 중...',
      update_restart_apply: '종료 후 자동 교체',
      update_failed: '업데이트 실패',
      update_release_btn: '릴리스',
      time_just_now: '방금 전',
      time_min_ago: '분 전',
      time_hr_ago: '시간 전',
      sec_background: '백그라운드 재생',
      bg_playback_label: '백그라운드 재생 유지',
      bg_playback_hint: '화면을 보지 않거나 창이 가려져도 재생 상태를 유지합니다.',
      unfocused_mode_label: '최소화 / Alt-Tab 오디오',
      unfocused_mode_hint: '창을 최소화하거나 다른 창으로 전환해도 노래/영상을 계속 듣습니다.',
      unfocused_mode_keep: '유지',
      unfocused_mode_attenuate: '감쇠',
      unfocused_mode_duck: '감쇠',
      unfocused_mode_mute: '음소거',
      unfocused_vol_label: '감쇠 음량 비율',
      out_of_range_label: '거리 이탈 동작',
      out_of_range_mute_keep: '음소거 유지',
      out_of_range_keep: '계속 재생',
      out_of_range_keep_playing: '계속 재생',
      out_of_range_stop: '종료',
      distance_atten_label: '거리 기반 음량 감쇠',
      bg_low_fps_label: '백그라운드 저주사율 절전',
      max_bg_browsers_label: '최대 백그라운드 브라우저',
      color_swatches: '추천 색상',
      apply_on_close_msg: '창을 닫으면 적용됩니다',
      apply_now_btn: '지금 적용',
      toast_applied_now: '설정을 즉시 적용했습니다',
      toast_reload_video: '영상 새로고침을 요청했습니다',
      toast_rpc_error: '요청 처리 실패',
      toast_update_started: '자동 업데이트 다운로드를 시작합니다',
      toast_browser_preview: '브라우저 열기 (미리보기)',
      standby_title: '재생 중인 영상이 없습니다',
      standby_title_offline: '시네마 스크린 대기 중',
      standby_desc: '스크린 연결이 지연되거나 로딩이 멈췄다면 아래 버튼으로 즉시 재동기화할 수 있습니다.',
      standby_desc_ready: '브라우저(G)를 열어 YouTube 영상을 대기열에 추가하거나 스크린 상태를 다시 확인하세요.',
      resync_btn: '스크린 재동기화',
      open_browser_btn: '영상 요청하기',
      sync_connected: '서버 연결됨',
      sync_disconnected: '연결 끊김',
      sync_screens: '스크린',
      sync_active: '활성',
      queue_empty_title: '대기 중인 영상이 없습니다',
      queue_empty_sub: 'G 키 또는 영상 추가 버튼으로 YouTube 영상을 신청하세요',
      history_placeholder: '제목 또는 요청자 검색...',
      history_empty_title: '시청 기록이 없습니다',
      history_empty_sub: '재생한 영상이 자동으로 이곳에 기록됩니다',
      history_nomatch: '검색 결과가 없습니다',
      history_rerequest: '다시 요청',
      history_times: '회 요청',
      sec_audio: '음향 · 재생',
      sec_ambient: '화면 · 앰비언트',
      sec_engine: '엔진 · 브라우저',
      vol_label: '시네마 음량',
      dist_label: '이탈 자동종료',
      dist_hint: '스크린에서 이 거리 이상 멀어지면 브라우저와 소리를 즉시 종료합니다.',
      dist_chunk: '청크만',
      cc_label: '자막 (CC)',
      alt_tab_label: 'Alt-Tab 음소거',
      crosshair_label: '재생 중 조준선 숨김',
      ambient_label: '앰비언트 라이트',
      ambient_int_label: '앰비언트 강도',
      ambient_spread_label: '앰비언트 확산',
      ambient_side_label: '세로 여백 블러',
      res_label: '브라우저 해상도',
      fps_label: '주사율 (FPS)',
      lang_label: '브라우저 언어',
      lang_hint: 'YouTube 플레이어 및 자막 기본 언어',
      hwaccel_label: '하드웨어 가속',
      hwaccel_hint: 'GPU 가속 및 Widevine DRM 활성화. 검은 화면 시 끄세요.',
      adguard_label: 'AdGuard DNS',
      adguard_hint: '내장 브라우저 전용 AdGuard DoH 광고·추적 차단',
      updates_label: '업데이트 알림',
      restart_tag: '재시작 필요',
      studio_presets: '테마 프리셋',
      studio_preview: '실시간 미리보기',
      studio_preview_sub: 'Pretendard · 자동 대비 · 키네틱 글래스',
      studio_preview_btn: '액션 버튼',
      studio_colors: '컬러 튜너',
      studio_target_accent: '강조색',
      studio_target_bg: '배경색',
      studio_target_text: '글자색',
      studio_auto_contrast: '글자 자동 대비',
      studio_surface: '표면 · 레이아웃',
      studio_opacity: '패널 불투명도',
      studio_radius: '모서리 둥글기 / 챔퍼',
      studio_radius_sharp: '샤프 컷',
      studio_width: '패널 너비 배율',
      studio_font: 'UI 폰트 스타일',
      font_scale_label: '글씨 크기',
      studio_accent_bar: '상단 강조선',
      studio_show_np: '재생 중 카드',
      studio_compact: '컴팩트 UI',
      studio_center_reset: '창 위치 중앙 초기화',
      studio_reset_all: '기본값 초기화',
      footer_hint: '닫기 · G 브라우저',
      toast_resync: '스크린 재동기화 요청을 전송했습니다',
      toast_reset_theme: 'UI 테마와 위치를 기본값으로 초기화했습니다',
      toast_reset_pos: '창 위치를 중앙으로 초기화했습니다',
      toast_rerequest: '영상을 대기열에 다시 요청했습니다',
      toast_skip: '스킵 투표를 전송했습니다 (/voteskip)',
      toast_replay: '처음부터 다시 재생 요청 (/replay)',
      preset_names: {
        teto: '테토 레드', obsidian: '옵시디언', neo: '네오 블루', peach: '피치 글래스',
        emerald: '에메랄드', violet: '바이올렛', sakura: '사쿠라', light: '라이트'
      },
      font_names: {
        modern: '모던', bold: '볼드', large: '크게', vanilla: '바닐라'
      }
    },
    en_us: {
      tab_queue: 'Queue',
      tab_settings: 'Settings',
      tab_theme: 'Studio',
      tab_history: 'History',
      btn_browser: 'Browser',
      queue_heading: 'Up Next',
      queue_add: 'Add Video',
      total_prefix: 'Total ',
      now_playing: 'ON AIR',
      paused: 'PAUSED',
      owner: 'YOU',
      by_prefix: 'by ',
      owner_hint: 'Only requester can seek or pause',
      replay: 'Replay',
      skip: 'Skip',
      play_label: 'PLAY',
      pause_label: 'PAUSE',
      reload_video: 'Reload',
      reload_video_tip: 'Force reload current screen video',
      state_loading: 'LOADING',
      state_buffering: 'BUFFERING',
      state_recovering: 'RECOVERING',
      state_suspended: 'BACKGROUND',
      state_error: 'ERROR',
      close_label: 'Close',
      delete_label: 'Delete',
      vote_up: 'Upvote',
      vote_down: 'Downvote',
      tip_drag_header: 'Drag to move window',
      tip_browser: 'Open video request browser',
      tip_mute: 'Toggle mute',
      tip_sync: 'Screen sync status',
      tip_update: 'Click to update',
      tip_open_release: 'Open release page',
      update_downloading: 'Downloading',
      update_verifying: 'Verifying...',
      update_restart_apply: 'Exit & Apply',
      update_failed: 'Update failed',
      update_release_btn: 'Release',
      time_just_now: 'just now',
      time_min_ago: 'm ago',
      time_hr_ago: 'h ago',
      sec_background: 'Background Playback',
      bg_playback_label: 'Keep Playing in Background',
      bg_playback_hint: 'Keeps playback alive when unfocused or obscured.',
      unfocused_mode_label: 'Minimized / Alt-Tab Audio',
      unfocused_mode_hint: 'Controls audio when the game window is minimized or unfocused.',
      unfocused_mode_keep: 'Keep',
      unfocused_mode_attenuate: 'Attenuate',
      unfocused_mode_duck: 'Duck',
      unfocused_mode_mute: 'Mute',
      unfocused_vol_label: 'Ducked Volume Scale',
      out_of_range_label: 'Out-of-Range Mode',
      out_of_range_mute_keep: 'Mute Keep',
      out_of_range_keep: 'Keep Playing',
      out_of_range_keep_playing: 'Keep Playing',
      out_of_range_stop: 'Stop',
      distance_atten_label: 'Distance Attenuation',
      bg_low_fps_label: 'Background Low-FPS Mode',
      max_bg_browsers_label: 'Max Background Browsers',
      color_swatches: 'Swatches',
      apply_on_close_msg: 'Takes effect when closing this window',
      apply_now_btn: 'Apply Now',
      toast_applied_now: 'Settings applied immediately',
      toast_reload_video: 'Requested video reload',
      toast_rpc_error: 'Request failed',
      toast_update_started: 'Auto-update download started',
      toast_browser_preview: 'Open browser (Preview)',
      standby_title: 'Nothing Playing',
      standby_title_offline: 'Cinema Screen Standby',
      standby_desc: 'If the screen stalled or failed to load, click below to resynchronize immediately.',
      standby_desc_ready: 'Open the browser (G) to queue a YouTube video or resync the cinema screen.',
      resync_btn: 'Resync Screen',
      open_browser_btn: 'Request Video',
      sync_connected: 'Connected',
      sync_disconnected: 'Offline',
      sync_screens: 'Screens',
      sync_active: 'Active',
      queue_empty_title: 'Queue is empty',
      queue_empty_sub: 'Press G or click Add Video to queue a YouTube video',
      history_placeholder: 'Search title or requester...',
      history_empty_title: 'No history yet',
      history_empty_sub: 'Played videos are automatically archived here',
      history_nomatch: 'No matching results',
      history_rerequest: 'Request',
      history_times: 'x',
      sec_audio: 'Audio & Playback',
      sec_ambient: 'Display & Ambient',
      sec_engine: 'Engine & Browser',
      vol_label: 'Cinema Volume',
      dist_label: 'Auto-Stop Range',
      dist_hint: 'Stops browser and audio when leaving this range.',
      dist_chunk: 'Chunk',
      cc_label: 'Subtitles (CC)',
      alt_tab_label: 'Mute Alt-Tab',
      crosshair_label: 'Hide Crosshair',
      ambient_label: 'Ambient Light',
      ambient_int_label: 'Ambient Intensity',
      ambient_spread_label: 'Ambient Spread',
      ambient_side_label: 'Vertical Blur',
      res_label: 'Resolution',
      fps_label: 'Refresh Rate',
      lang_label: 'Browser Language',
      lang_hint: 'Default language for YouTube UI and captions',
      hwaccel_label: 'Hardware Accel',
      hwaccel_hint: 'Enables GPU & Widevine DRM. Turn off on black screen.',
      adguard_label: 'AdGuard DNS',
      adguard_hint: 'Embedded-browser DoH ad/tracker blocking',
      updates_label: 'Update Alerts',
      restart_tag: 'Restart',
      studio_presets: 'Theme Presets',
      studio_preview: 'Live Preview',
      studio_preview_sub: 'Pretendard · Auto Contrast · Kinetic Glass',
      studio_preview_btn: 'Action',
      studio_colors: 'Color Tuner',
      studio_target_accent: 'Accent',
      studio_target_bg: 'Background',
      studio_target_text: 'Text',
      studio_auto_contrast: 'Auto Contrast',
      studio_surface: 'Surface & Layout',
      studio_opacity: 'Panel Opacity',
      studio_radius: 'Corner Radius / Chamfer',
      studio_radius_sharp: 'SHARP',
      studio_width: 'Panel Width Scale',
      studio_font: 'UI Font Style',
      font_scale_label: 'Font Size',
      studio_accent_bar: 'Top Accent Bar',
      studio_show_np: 'Now Playing Card',
      studio_compact: 'Compact UI',
      studio_center_reset: 'Center Panel',
      studio_reset_all: 'Reset Defaults',
      footer_hint: 'Close · G Browser',
      toast_resync: 'Screen resync request sent',
      toast_reset_theme: 'Theme & position reset to defaults',
      toast_reset_pos: 'Panel centered',
      toast_rerequest: 'Video re-requested to queue',
      toast_skip: 'Vote skip sent (/voteskip)',
      toast_replay: 'Replay requested (/replay)',
      preset_names: {
        teto: 'Teto Red', obsidian: 'Obsidian', neo: 'Neo Blue', peach: 'Peach Glass',
        emerald: 'Emerald', violet: 'Violet', sakura: 'Sakura', light: 'Light'
      },
      font_names: {
        modern: 'Modern', bold: 'Bold', large: 'Large', vanilla: 'Vanilla'
      }
    },
    ja_jp: {
      tab_queue: 'キュー',
      tab_settings: '設定',
      tab_theme: 'デザイン',
      tab_history: '履歴',
      btn_browser: 'ブラウザ',
      queue_heading: '再生待ち',
      queue_add: '動画追加',
      total_prefix: '合計 ',
      now_playing: '再生中',
      paused: '一時停止',
      owner: '自分',
      by_prefix: '投稿: ',
      owner_hint: '自分のリクエストのみ操作可能',
      replay: '最初から',
      skip: 'スキップ',
      play_label: '再生',
      pause_label: '停止',
      reload_video: '再読込',
      reload_video_tip: '現在のスクリーン動画を再読み込み',
      state_loading: '読込中',
      state_buffering: 'バッファ中',
      state_recovering: '自動復旧中',
      state_suspended: 'バックグラウンド',
      state_error: 'エラー',
      close_label: '閉じる',
      delete_label: '削除',
      vote_up: '高評価',
      vote_down: '低評価',
      tip_drag_header: 'ドラッグして移動',
      tip_browser: 'リクエストブラウザを開く',
      tip_mute: 'ミュート切替',
      tip_sync: 'スクリーン同期状態',
      tip_update: 'クリックして更新',
      tip_open_release: 'リリースページを開く',
      update_downloading: 'ダウンロード',
      update_verifying: '検証中...',
      update_restart_apply: '終了して自動更新',
      update_failed: '更新失敗',
      update_release_btn: 'リリース',
      time_just_now: 'たった今',
      time_min_ago: '分前',
      time_hr_ago: '時間前',
      sec_background: 'バックグラウンド再生',
      bg_playback_label: 'バックグラウンド再生維持',
      bg_playback_hint: '画面から離れても再生状態を維持します。',
      unfocused_mode_label: '最小化 / 非アクティブ時の音声',
      unfocused_mode_hint: 'ウィンドウ最小化や他ウィンドウ切替時の音声動作',
      unfocused_mode_keep: '維持',
      unfocused_mode_attenuate: '減衰',
      unfocused_mode_duck: '減衰',
      unfocused_mode_mute: '消音',
      unfocused_vol_label: '減衰音量割合',
      out_of_range_label: '範囲外の動作',
      out_of_range_mute_keep: '消音維持',
      out_of_range_keep: '再生継続',
      out_of_range_keep_playing: '再生継続',
      out_of_range_stop: '停止',
      distance_atten_label: '距離による音量減衰',
      bg_low_fps_label: 'バックグラウンド省FPS',
      max_bg_browsers_label: '最大バックグラウンド数',
      color_swatches: 'おすすめ色',
      apply_on_close_msg: 'ウィンドウを閉じると適用されます',
      apply_now_btn: '今すぐ適用',
      toast_applied_now: '設定を即時適用しました',
      toast_reload_video: '動画の再読み込みを要求しました',
      toast_rpc_error: '処理に失敗しました',
      toast_update_started: '自動更新を開始します',
      toast_browser_preview: 'ブラウザを開く (プレビュー)',
      standby_title: '再生中の動画はありません',
      standby_title_offline: 'スクリーン待機中',
      standby_desc: 'ロードが止まった場合は下のボタンで再同期できます。',
      standby_desc_ready: 'ブラウザ(G)でYouTube動画を追加するか再同期してください。',
      resync_btn: 'スクリーン再同期',
      open_browser_btn: '動画リクエスト',
      sync_connected: '接続済',
      sync_disconnected: '切断',
      sync_screens: 'スクリーン',
      sync_active: '有効',
      queue_empty_title: '待機中の動画はありません',
      queue_empty_sub: 'Gキーまたは追加ボタンからリクエストしてください',
      history_placeholder: 'タイトル・投稿者を検索...',
      history_empty_title: '視聴履歴はありません',
      history_empty_sub: '再生した動画がここに保存されます',
      history_nomatch: '一致する結果がありません',
      history_rerequest: '再リクエスト',
      history_times: '回',
      sec_audio: 'オーディオ · 再生',
      sec_ambient: '画面 · アンビエント',
      sec_engine: 'エンジン · ブラウザ',
      vol_label: 'シネマ音量',
      dist_label: '自動停止距離',
      dist_hint: 'この距離を超えるとブラウザと音声を停止します。',
      dist_chunk: 'チャンクのみ',
      cc_label: '字幕 (CC)',
      alt_tab_label: 'Alt-Tab 消音',
      crosshair_label: '照準を隠す',
      ambient_label: 'アンビエントライト',
      ambient_int_label: 'アンビエント強度',
      ambient_spread_label: 'アンビエント拡散',
      ambient_side_label: '縦余白ブラー',
      res_label: '解像度',
      fps_label: 'フレームレート',
      lang_label: 'ブラウザ言語',
      lang_hint: 'YouTube UIおよび字幕の優先言語',
      hwaccel_label: 'ハードウェア加速',
      hwaccel_hint: 'GPU加速とDRMを有効化。黒画面時はオフに。',
      adguard_label: 'AdGuard DNS',
      adguard_hint: '内蔵ブラウザ専用AdGuard DoH広告ブロック',
      updates_label: '更新通知',
      restart_tag: '再起動',
      studio_presets: 'テーマプリセット',
      studio_preview: 'ライブプレビュー',
      studio_preview_sub: 'Pretendard · 自動コントラスト',
      studio_preview_btn: 'ボタン',
      studio_colors: 'カラーチューナー',
      studio_target_accent: 'アクセント',
      studio_target_bg: '背景',
      studio_target_text: '文字',
      studio_auto_contrast: '自動コントラスト',
      studio_surface: 'レイアウト',
      studio_opacity: '不透明度',
      studio_radius: '角丸 / 面取り',
      studio_radius_sharp: 'シャープ',
      studio_width: 'パネル幅倍率',
      studio_font: 'フォント',
      font_scale_label: '文字サイズ',
      studio_accent_bar: '上部ライン',
      studio_show_np: '再生中カード',
      studio_compact: 'コンパクトUI',
      studio_center_reset: '中央に戻す',
      studio_reset_all: '初期化',
      footer_hint: '閉じる · G ブラウザ · ヘッダー移動',
      toast_resync: 'スクリーン再同期を送信しました',
      toast_reset_theme: 'テーマを初期化しました',
      toast_reset_pos: '位置を中央に戻しました',
      toast_rerequest: '再リクエストを送信しました',
      toast_skip: 'スキップ投票を送信しました',
      toast_replay: 'リプレイを送信しました',
      preset_names: {
        teto: 'テトレッド', obsidian: 'オブシディアン', neo: 'ネオブルー', peach: 'ピーチ',
        emerald: 'エメラルド', violet: 'バイオレット', sakura: 'サクラ', light: 'ライト'
      },
      font_names: { modern: 'モダン', bold: 'ボールド', large: '大', vanilla: '標準' }
    },
    zh_cn: {
      tab_queue: '队列',
      tab_settings: '设置',
      tab_theme: '外观',
      tab_history: '历史',
      btn_browser: '浏览器',
      queue_heading: '待播列表',
      queue_add: '添加视频',
      total_prefix: '总计 ',
      now_playing: '播放中',
      paused: '已暂停',
      owner: '我的点播',
      by_prefix: '点播: ',
      owner_hint: '仅点播者可拖动进度或暂停',
      replay: '重播',
      skip: '跳过',
      play_label: '播放',
      pause_label: '暂停',
      reload_video: '刷新视频',
      reload_video_tip: '强制重新加载当前屏幕视频',
      state_loading: '加载中',
      state_buffering: '缓冲中',
      state_recovering: '自动恢复中',
      state_suspended: '后台中',
      state_error: '错误',
      close_label: '关闭',
      delete_label: '删除',
      vote_up: '赞',
      vote_down: '踩',
      tip_drag_header: '拖动以移动窗口',
      tip_browser: '打开点播浏览器',
      tip_mute: '切换静音',
      tip_sync: '屏幕同步状态',
      tip_update: '点击更新',
      tip_open_release: '打开发布页',
      update_downloading: '下载中',
      update_verifying: '校验中...',
      update_restart_apply: '退出并自动更新',
      update_failed: '更新失败',
      update_release_btn: '发布页',
      time_just_now: '刚刚',
      time_min_ago: '分钟前',
      time_hr_ago: '小时前',
      sec_background: '后台播放',
      bg_playback_label: '保持后台播放',
      bg_playback_hint: '窗口失焦或离开屏幕时保持播放状态。',
      unfocused_mode_label: '最小化 / 切窗音频',
      unfocused_mode_hint: '窗口最小化或切换窗口时的音频行为',
      unfocused_mode_keep: '保持',
      unfocused_mode_attenuate: '降低',
      unfocused_mode_duck: '降低',
      unfocused_mode_mute: '静音',
      unfocused_vol_label: '降低音量比例',
      out_of_range_label: '超出距离行为',
      out_of_range_mute_keep: '静音保持',
      out_of_range_keep: '继续播放',
      out_of_range_keep_playing: '继续播放',
      out_of_range_stop: '停止',
      distance_atten_label: '距离音量衰减',
      bg_low_fps_label: '后台低帧率省电',
      max_bg_browsers_label: '最大后台浏览器数',
      color_swatches: '推荐色',
      apply_on_close_msg: '关闭窗口后生效',
      apply_now_btn: '立即应用',
      toast_applied_now: '已立即应用设置',
      toast_reload_video: '已请求刷新视频',
      toast_rpc_error: '操作失败',
      toast_update_started: '开始自动下载更新',
      toast_browser_preview: '打开浏览器 (预览)',
      standby_title: '当前没有播放视频',
      standby_title_offline: '影院屏幕待机中',
      standby_desc: '如果屏幕卡住或未加载，可点击下方按钮立即重新同步。',
      standby_desc_ready: '按 G 打开浏览器添加 YouTube 视频或重新同步屏幕。',
      resync_btn: '重新同步屏幕',
      open_browser_btn: '点播视频',
      sync_connected: '已连接',
      sync_disconnected: '已断开',
      sync_screens: '屏幕',
      sync_active: '活跃',
      queue_empty_title: '队列为空',
      queue_empty_sub: '按 G 或点击添加视频来点播 YouTube 内容',
      history_placeholder: '搜索标题或点播者...',
      history_empty_title: '暂无观看记录',
      history_empty_sub: '播放过的视频会自动记录在这里',
      history_nomatch: '无匹配结果',
      history_rerequest: '重新点播',
      history_times: '次',
      sec_audio: '音频 · 播放',
      sec_ambient: '显示 · 氛围光',
      sec_engine: '引擎 · 浏览器',
      vol_label: '影院音量',
      dist_label: '离开自动停止',
      dist_hint: '超出此距离后自动关闭浏览器与音频。',
      dist_chunk: '仅区块',
      cc_label: '字幕 (CC)',
      alt_tab_label: '切窗静音',
      crosshair_label: '隐藏准星',
      ambient_label: '氛围灯效',
      ambient_int_label: '氛围强度',
      ambient_spread_label: '氛围扩散',
      ambient_side_label: '竖屏两侧模糊',
      res_label: '分辨率',
      fps_label: '刷新率',
      lang_label: '浏览器语言',
      lang_hint: 'YouTube 界面及字幕默认语言',
      hwaccel_label: '硬件加速',
      hwaccel_hint: '启用 GPU 加速与 DRM，黑屏请关闭。',
      adguard_label: 'AdGuard DNS',
      adguard_hint: '仅内置浏览器使用 AdGuard DoH 去广告',
      updates_label: '更新提醒',
      restart_tag: '需重启',
      studio_presets: '主题预设',
      studio_preview: '实时预览',
      studio_preview_sub: 'Pretendard · 自动对比度',
      studio_preview_btn: '按钮',
      studio_colors: '颜色调节',
      studio_target_accent: '强调色',
      studio_target_bg: '背景色',
      studio_target_text: '文字色',
      studio_auto_contrast: '自动对比度',
      studio_surface: '表面 · 布局',
      studio_opacity: '面板不透明度',
      studio_radius: '圆角 / 切角',
      studio_radius_sharp: '锐利切角',
      studio_width: '面板宽度缩放',
      studio_font: '字体样式',
      font_scale_label: '字体大小',
      studio_accent_bar: '顶部强调线',
      studio_show_np: '显示播放卡片',
      studio_compact: '紧凑模式',
      studio_center_reset: '窗口居中',
      studio_reset_all: '恢复默认',
      footer_hint: '关闭 · G 浏览器 · 拖动标题栏',
      toast_resync: '已发送屏幕重新同步请求',
      toast_reset_theme: '已恢复默认主题与位置',
      toast_reset_pos: '窗口已居中',
      toast_rerequest: '已重新点播视频',
      toast_skip: '已发送跳过投票 (/voteskip)',
      toast_replay: '已请求从头播放 (/replay)',
      preset_names: {
        teto: 'Teto 红', obsidian: '曜石黑', neo: '新锐蓝', peach: '蜜桃玻璃',
        emerald: '祖母绿', violet: '紫罗兰', sakura: '樱花粉', light: '浅色'
      },
      font_names: { modern: '现代', bold: '粗体', large: '大号', vanilla: '原版' }
    }
  };

  /* Fallback geometric SVG cover encoded as data URI (never breaks offline) */
  function makeFallbackThumb(label = 'NO SIGNAL') {
    const safe = String(label || 'CINEMA').replace(/[<>&"]/g, '');
    const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 320 180">
      <defs>
        <linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stop-color="#1f2330"/>
          <stop offset="100%" stop-color="#0d0f15"/>
        </linearGradient>
      </defs>
      <rect width="320" height="180" fill="url(#g)"/>
      <g stroke="rgba(255,255,255,0.08)" stroke-width="1">
        <path d="M0 45h320M0 90h320M0 135h320M80 0v180M160 0v180M240 0v180"/>
      </g>
      <polygon points="160,52 192,90 160,128 128,90" fill="none" stroke="rgba(230,57,86,0.65)" stroke-width="2.5"/>
      <polygon points="153,77 177,90 153,103" fill="rgba(255,255,255,0.85)"/>
      <text x="160" y="154" text-anchor="middle" fill="rgba(255,255,255,0.48)" font-family="sans-serif" font-size="11" font-weight="700" letter-spacing="3">${safe.slice(0, 14).toUpperCase()}</text>
    </svg>`;
    return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
  }

  const FALLBACK_COVER = makeFallbackThumb('CINEMA DECK');
  const COLOR_SWATCHES = ['#E63956', '#3B82F6', '#10B981', '#F59E0B', '#9B5DE5', '#EC6B9E', '#15131B', '#F5F6FA'];

  /* App State */
  let state = null;
  let currentRoute = 'queue';
  let activeColorTarget = 'accent'; // 'accent' | 'bg' | 'text'
  let historyQuery = '';
  let lastVolumeNonZero = 0.5;
  let isSeeking = false;
  let seekHoverRatio = 0;
  let isDraggingShell = false;
  let dragStartX = 0;
  let dragStartY = 0;
  let dragBaseOffsetX = 0;
  let dragBaseOffsetY = 0;
  let dragThrottleTimer = null;
  let activeInputFocused = false;
  let settingsHydrated = false;
  let themeHydrated = false;
  let activeRangeDrag = false;
  let hsvDragging = false;
  let openDropdownEl = null;
  let lastUpdateStatus = 'IDLE';
  let currentHsv = { h: 350, s: 0.75, v: 0.90 };
  let lastQueueSig = '';
  let lastHistorySig = '';
  let lastNpVideoSig = '';
  let lastStandbySig = '';
  let lastSettingsSig = '';
  let lastThemeSig = '';
  let lastThemeAppliedSig = '';
  let lastChromeSig = '';
  let lastNpDynSig = '';
  let seekTrackWidth = 0;
  let dragMaxX = 0;
  let dragMaxY = 0;
  let dragPendingX = 0;
  let dragPendingY = 0;
  let dragRafId = 0;
  let seekRafId = 0;
  let rangeRafId = 0;
  let pendingRangeEvent = null;
  let isOpen = false;
  let hideTimer = null;

  const isNativeBridge = () => typeof window.cinemaQuery === 'function';

  function rpc(action, payload = {}) {
    if (!isNativeBridge()) {
      return Promise.resolve({ ok: true, mock: true });
    }
    return new Promise((resolve, reject) => {
      try {
        window.cinemaQuery({
          request: JSON.stringify({ action, ...payload }),
          onSuccess: (res) => {
            try {
              resolve(res ? JSON.parse(res) : { ok: true });
            } catch {
              resolve({ ok: true });
            }
          },
          onFailure: (code, msg) => reject(new Error(msg || String(code)))
        });
      } catch (err) {
        reject(err);
      }
    });
  }

  function rpcSafe(action, payload = {}, onFail = null) {
    return rpc(action, payload).then((res) => {
      if (res && res.ok === false) {
        const msg = res.error ? `${t('toast_rpc_error')}: ${res.error}` : t('toast_rpc_error');
        showToast(msg, { kind: 'error' });
        if (typeof onFail === 'function') onFail(res);
      }
      return res;
    }).catch((err) => {
      const msg = err && err.message ? `${t('toast_rpc_error')}: ${err.message}` : t('toast_rpc_error');
      showToast(msg, { kind: 'error' });
      if (typeof onFail === 'function') onFail(err);
      return { ok: false, error: String(err) };
    });
  }

  function sanitizeThumbUrl(url) {
    if (!url || typeof url !== 'string') return FALLBACK_COVER;
    const trimmed = url.trim();
    const lower = trimmed.toLowerCase();
    if (lower.startsWith('http://') || lower.startsWith('https://') || lower.startsWith('data:image/')) {
      return trimmed;
    }
    return FALLBACK_COVER;
  }

  /* Helpers */
  function escapeHtml(val) {
    return String(val ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function t(key) {
    const loc = (state && state.locale) || 'en_us';
    const dict = I18N[loc] || I18N.en_us;
    return dict[key] !== undefined ? dict[key] : (I18N.en_us[key] || key);
  }

  function presetName(key) {
    const loc = (state && state.locale) || 'en_us';
    const dict = I18N[loc] || I18N.en_us;
    return (dict.preset_names && dict.preset_names[key]) || key.toUpperCase();
  }

  function fontName(key) {
    const loc = (state && state.locale) || 'en_us';
    const dict = I18N[loc] || I18N.en_us;
    return (dict.font_names && dict.font_names[key]) || key;
  }

  function formatTime(sec) {
    const s = Math.max(0, Math.floor(Number(sec) || 0));
    const h = Math.floor(s / 3600);
    const m = Math.floor((s % 3600) / 60);
    const rem = s % 60;
    const mm = h > 0 ? String(m).padStart(2, '0') : String(m);
    const ss = String(rem).padStart(2, '0');
    return h > 0 ? `${h}:${mm}:${ss}` : `${mm}:${ss}`;
  }

  function formatRelativeTime(ts) {
    if (!ts) return '';
    const diffSec = Math.max(0, Math.floor((Date.now() - Number(ts)) / 1000));
    if (diffSec < 60) return t('time_just_now');
    if (diffSec < 3600) return `${Math.floor(diffSec / 60)}${t('time_min_ago')}`;
    if (diffSec < 86400) return `${Math.floor(diffSec / 3600)}${t('time_hr_ago')}`;
    const d = new Date(Number(ts));
    return `${d.getFullYear()}.${String(d.getMonth() + 1).padStart(2, '0')}.${String(d.getDate()).padStart(2, '0')}`;
  }

  function clamp(v, min, max) {
    return Math.min(max, Math.max(min, v));
  }

  function parseHex(hex, fallback = '#E63956') {
    const clean = String(hex || fallback).trim().replace(/^#/, '');
    const full = clean.length === 3
      ? clean.split('').map(c => c + c).join('')
      : clean;
    if (!/^[0-9a-fA-F]{6}$/.test(full)) {
      return parseHex(fallback, '#E63956');
    }
    return {
      r: parseInt(full.slice(0, 2), 16),
      g: parseInt(full.slice(2, 4), 16),
      b: parseInt(full.slice(4, 6), 16),
      hex: '#' + full.toUpperCase()
    };
  }

  function rgbToHex(r, g, b) {
    const c = (n) => clamp(Math.round(n), 0, 255).toString(16).padStart(2, '0').toUpperCase();
    return `#${c(r)}${c(g)}${c(b)}`;
  }

  function luminance({ r, g, b }) {
    const lin = [r, g, b].map(v => {
      const s = v / 255;
      return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    });
    return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2];
  }

  function contrastRatio(rgbA, rgbB) {
    const l1 = luminance(rgbA);
    const l2 = luminance(rgbB);
    return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
  }

  function mixRgb(a, b, t) {
    const u = 1 - t;
    return {
      r: Math.round(a.r * u + b.r * t),
      g: Math.round(a.g * u + b.g * t),
      b: Math.round(a.b * u + b.b * t)
    };
  }

  function blendOver(fg, alpha, bg) {
    return mixRgb(bg, fg, clamp(alpha, 0, 1));
  }

  function solveAccessibleAccentText(accent, bg, isLight) {
    const white = { r: 255, g: 255, b: 255 };
    const ink = { r: 17, g: 19, b: 26 };
    const cardSurface = isLight ? blendOver(white, 0.56, bg) : blendOver(white, 0.09, bg);
    const softTint = blendOver(accent, isLight ? 0.16 : 0.17, cardSurface);
    const target = isLight ? ink : white;
    let candidate = { r: accent.r, g: accent.g, b: accent.b };
    for (let i = 0; i < 32; i++) {
      const minRatio = Math.min(
        contrastRatio(candidate, bg),
        contrastRatio(candidate, cardSurface),
        contrastRatio(candidate, softTint)
      );
      if (minRatio >= 4.8) break;
      candidate = mixRgb(candidate, target, 0.10);
    }
    return rgbToHex(candidate.r, candidate.g, candidate.b);
  }

  function hexAlpha(rgb, a) {
    return `rgba(${rgb.r}, ${rgb.g}, ${rgb.b}, ${clamp(a, 0, 1).toFixed(3)})`;
  }

  function rgbToHsv(r, g, b) {
    const rn = r / 255, gn = g / 255, bn = b / 255;
    const max = Math.max(rn, gn, bn), min = Math.min(rn, gn, bn);
    const d = max - min;
    let h = 0;
    if (d !== 0) {
      if (max === rn) h = ((gn - bn) / d + (gn < bn ? 6 : 0)) / 6;
      else if (max === gn) h = ((bn - rn) / d + 2) / 6;
      else h = ((rn - gn) / d + 4) / 6;
    }
    const s = max === 0 ? 0 : d / max;
    return { h: h * 360, s, v: max };
  }

  function hsvToHex(h, s, v) {
    const hn = ((h % 360) + 360) % 360;
    const c = v * s;
    const x = c * (1 - Math.abs(((hn / 60) % 2) - 1));
    const m = v - c;
    let r = 0, g = 0, b = 0;
    if (hn < 60) { r = c; g = x; }
    else if (hn < 120) { r = x; g = c; }
    else if (hn < 180) { g = c; b = x; }
    else if (hn < 240) { g = x; b = c; }
    else if (hn < 300) { r = x; b = c; }
    else { r = c; b = x; }
    return rgbToHex((r + m) * 255, (g + m) * 255, (b + m) * 255);
  }

  function showToast(message, opts = {}) {
    const container = document.getElementById('toast-container');
    if (!container) return;
    const el = document.createElement('div');
    el.className = 'toast' + (opts.kind === 'error' ? ' toast--error' : '');
    const msgSpan = document.createElement('span');
    msgSpan.textContent = message;
    el.appendChild(msgSpan);
    if (opts.actionLabel && typeof opts.onAction === 'function') {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'toast-action-btn';
      btn.textContent = opts.actionLabel;
      btn.addEventListener('click', () => {
        opts.onAction();
        el.remove();
      });
      el.appendChild(btn);
    }
    container.appendChild(el);
    while (container.children.length > 3) {
      container.firstChild.remove();
    }
    const duration = opts.duration || (opts.actionLabel ? 4200 : 2400);
    setTimeout(() => {
      if (!el.isConnected) return;
      el.classList.add('is-leaving');
      setTimeout(() => el.remove(), 220);
    }, duration);
  }

  function closeAllDropdowns() {
    document.querySelectorAll('.cinema-dropdown-menu.is-open').forEach(menu => {
      menu.classList.remove('is-open');
      if (menu.parentElement === document.body && openDropdownEl) {
        openDropdownEl.appendChild(menu);
      } else if (menu.parentElement === document.body) {
        menu.remove();
      }
    });
    if (openDropdownEl) {
      openDropdownEl.classList.remove('is-open');
      openDropdownEl.querySelector('.cinema-dropdown-trigger')?.setAttribute('aria-expanded', 'false');
      openDropdownEl = null;
    }
  }

  function notifyInputFocus(focused) {
    if (activeInputFocused === focused) return;
    activeInputFocused = focused;
    rpc('inputFocused', { focused: Boolean(focused) });
  }

  function updateRangeFill(el) {
    if (!el) return;
    const min = Number(el.min) || 0;
    const max = Number(el.max) || 100;
    const val = Number(el.value) || 0;
    const pct = max === min ? 0 : ((val - min) / (max - min)) * 100;
    el.style.setProperty('--pct', `${clamp(pct, 0, 100).toFixed(2)}%`);
  }

  function attachThumbFallback(imgEl) {
    if (!imgEl) return;
    imgEl.addEventListener('error', () => {
      if (imgEl.dataset.fallbackApplied) return;
      imgEl.dataset.fallbackApplied = '1';
      imgEl.src = FALLBACK_COVER;
    }, { once: true });
  }

  /* ==========================================================================
     THEME ENGINE (Adaptive Dark / Light Glass + Chamfer/Radius + Clamp)
     ========================================================================== */
  function applyTheme(force = false) {
    if (!state || !state.settings) return;
    const s = state.settings;
    const root = document.documentElement;
    const shell = document.getElementById('cinema-shell');

    const fontScale = clamp(Number(s.uiFontScale ?? 1.0), 0.75, 2.00);
    const effectiveFontScale = fontScale * (s.uiFontStyle === 'large' ? 1.08 : 1.0);
    const chromeFontScale = Math.min(effectiveFontScale, 1.16);
    const ox = Number(s.uiOffsetX) || 0;
    const oy = Number(s.uiOffsetY) || 0;

    const dpiScale = clamp(Number(state.dpiScale || 1.0), 1.0, 2.0);
    const themeSig = `${dpiScale.toFixed(2)}|${s.uiAccentColor}|${s.uiPanelBgColor}|${s.uiPanelAlpha}|${s.uiCornerRadius}|${s.uiScaleWidth}|${s.uiTextMode}|${s.uiTextColor}|${s.uiFontStyle}|${fontScale.toFixed(2)}|${s.uiCompactMode}|${s.uiAccentBar}|${Math.round(ox)}|${Math.round(oy)}`;
    if (!force && themeSig === lastThemeAppliedSig) return;
    lastThemeAppliedSig = themeSig;
    root.style.setProperty('--ui-dpi-scale', dpiScale.toFixed(2));

    const accent = parseHex(s.uiAccentColor, '#E63956');
    const bg = parseHex(s.uiPanelBgColor, '#15131B');
    const alpha = clamp(Number(s.uiPanelAlpha ?? 0.90), 0.25, 1.0);
    const radius = clamp(Math.round(Number(s.uiCornerRadius ?? 8)), 0, 20);
    const scaleW = clamp(Number(s.uiScaleWidth ?? 1.0), 0.72, 1.38);

    const bgLum = luminance(bg);
    const isLight = bgLum > 0.42;
    const whiteRgb = { r: 255, g: 255, b: 255 };
    const darkInkRgb = { r: 17, g: 19, b: 26 };
    const accentContrast = contrastRatio(accent, whiteRgb) >= contrastRatio(accent, darkInkRgb)
      ? '#FFFFFF'
      : '#11131A';
    const accentTextHex = solveAccessibleAccentText(accent, bg, isLight);

    let primaryText = isLight ? '#151823' : '#F5F6FA';
    let secondaryText = isLight ? 'rgba(21, 24, 35, 0.72)' : 'rgba(245, 246, 250, 0.74)';
    let mutedText = isLight ? 'rgba(21, 24, 35, 0.50)' : 'rgba(245, 246, 250, 0.50)';

    if (s.uiTextMode === 'custom' && s.uiTextColor) {
      const custom = parseHex(s.uiTextColor, primaryText);
      primaryText = custom.hex;
      secondaryText = hexAlpha(custom, 0.74);
      mutedText = hexAlpha(custom, 0.50);
    }

    document.body.dataset.mode = isLight ? 'light' : 'dark';
    document.body.dataset.font = s.uiFontStyle || 'modern';
    document.body.classList.toggle('is-compact', Boolean(s.uiCompactMode));
    document.body.classList.toggle('is-font-xl', fontScale >= 1.65);
    document.body.classList.toggle('no-accent-bar', s.uiAccentBar === false);

    root.style.setProperty('--font-scale', effectiveFontScale.toFixed(3));
    root.style.setProperty('--font-scale-chrome', chromeFontScale.toFixed(3));
    root.style.setProperty('--accent', accent.hex);
    root.style.setProperty('--accent-text', accentTextHex);
    root.style.setProperty('--accent-r', accent.r);
    root.style.setProperty('--accent-g', accent.g);
    root.style.setProperty('--accent-b', accent.b);
    root.style.setProperty('--accent-contrast', accentContrast);
    root.style.setProperty('--accent-soft', hexAlpha(accent, isLight ? 0.16 : 0.17));
    root.style.setProperty('--accent-mid', hexAlpha(accent, isLight ? 0.44 : 0.38));
    root.style.setProperty('--accent-glow', hexAlpha(accent, isLight ? 0.30 : 0.50));

    root.style.setProperty('--bg-r', bg.r);
    root.style.setProperty('--bg-g', bg.g);
    root.style.setProperty('--bg-b', bg.b);
    root.style.setProperty('--panel-alpha', alpha.toFixed(2));
    root.style.setProperty('--shell-bg', hexAlpha(bg, alpha));

    if (isLight) {
      root.style.setProperty('--surface-1', 'rgba(255, 255, 255, 0.44)');
      root.style.setProperty('--surface-2', 'rgba(255, 255, 255, 0.68)');
      root.style.setProperty('--surface-3', 'rgba(255, 255, 255, 0.86)');
      root.style.setProperty('--surface-sunk', 'rgba(15, 23, 42, 0.08)');
      root.style.setProperty('--border-subtle', 'rgba(15, 23, 42, 0.12)');
      root.style.setProperty('--border-strong', 'rgba(15, 23, 42, 0.24)');
      root.style.setProperty('--stripe-color', 'rgba(15, 23, 42, 0.025)');
    } else {
      root.style.setProperty('--surface-1', 'rgba(255, 255, 255, 0.048)');
      root.style.setProperty('--surface-2', 'rgba(255, 255, 255, 0.088)');
      root.style.setProperty('--surface-3', 'rgba(255, 255, 255, 0.14)');
      root.style.setProperty('--surface-sunk', 'rgba(0, 0, 0, 0.36)');
      root.style.setProperty('--border-subtle', 'rgba(255, 255, 255, 0.11)');
      root.style.setProperty('--border-strong', 'rgba(255, 255, 255, 0.24)');
      root.style.setProperty('--stripe-color', 'rgba(255, 255, 255, 0.030)');
    }

    root.style.setProperty('--text-primary', primaryText);
    root.style.setProperty('--text-secondary', secondaryText);
    root.style.setProperty('--text-muted', mutedText);

    root.style.setProperty('--radius-px', `${radius}px`);
    root.style.setProperty('--shell-radius', `${radius}px`);
    root.style.setProperty('--card-radius', `${Math.max(2, Math.round(radius * 0.72))}px`);
    root.style.setProperty('--ctrl-radius', `${Math.max(2, Math.round(radius * 0.48))}px`);
    root.style.setProperty('--scale-width', scaleW.toFixed(2));

    if (shell) {
      if (radius <= 2) {
        shell.dataset.radiusMode = 'chamfer';
        root.style.setProperty('--shell-chamfer', '15px');
        root.style.setProperty('--card-chamfer', '10px');
        root.style.setProperty('--ctrl-chamfer', '6px');
      } else if (radius <= 10) {
        shell.dataset.radiusMode = 'hybrid';
        const c = Math.max(6, 14 - Math.round(radius * 0.6));
        root.style.setProperty('--shell-chamfer', `${c}px`);
        root.style.setProperty('--card-chamfer', `${Math.max(4, Math.round(c * 0.68))}px`);
        root.style.setProperty('--ctrl-chamfer', `${Math.max(3, Math.round(c * 0.45))}px`);
      } else {
        shell.dataset.radiusMode = 'round';
      }
    }

    applyClampedOffset(ox, oy);
    const resetPosBtn = document.getElementById('btn-center-reset');
    if (resetPosBtn) {
      resetPosBtn.classList.toggle('hidden', Math.abs(ox) < 2 && Math.abs(oy) < 2);
    }

    const previewMode = document.getElementById('live-preview-mode-badge');
    if (previewMode) {
      previewMode.textContent = isLight ? 'LIGHT GLASS' : 'DARK GLASS';
    }
    requestAnimationFrame(() => positionTabIndicator());
  }

  function applyClampedOffset(rawX, rawY) {
    const shell = document.getElementById('cinema-shell');
    const root = document.documentElement;
    if (!shell) return { x: 0, y: 0 };
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    const rect = shell.getBoundingClientRect();
    const maxX = Math.max(0, Math.floor((vw - rect.width) / 2) - 8);
    const maxY = Math.max(0, Math.floor((vh - rect.height) / 2) - 8);
    const cx = clamp(Math.round(rawX), -maxX, maxX);
    const cy = clamp(Math.round(rawY), -maxY, maxY);
    root.style.setProperty('--offset-x', `${cx}px`);
    root.style.setProperty('--offset-y', `${cy}px`);
    return { x: cx, y: cy };
  }

  /* ==========================================================================
     STATIC I18N & CHROME SYNC
     ========================================================================== */
  function syncChrome(force = false) {
    if (!state) return;
    const s = state.settings || {};
    const sync = state.sync || {};
    const volPct = clamp(Math.round((Number(s.volume ?? 0.5)) * 100), 0, 100);
    const upd = state.update || {};
    const chromeSig = `${state.locale}|${currentRoute}|${upd.current}|${upd.available}|${upd.latest}|${upd.status}|${Math.round((upd.progress || 0) * 100)}|${upd.canAutoUpdate}|${upd.error}|${state.keybinds?.queue}|${state.keybinds?.browser}|${volPct}|${s.subtitlesEnabled}|${s.browserResolution}|${s.browserRefreshRate}|${sync.connected}|${sync.screensReceived}|${sync.screenCount}|${sync.activeScreenCount}`;
    if (!force && chromeSig === lastChromeSig) return;
    lastChromeSig = chromeSig;

    document.querySelectorAll('[data-i18n]').forEach(el => {
      el.textContent = t(el.dataset.i18n);
    });
    document.querySelectorAll('[data-tip-key]').forEach(el => {
      el.setAttribute('data-tip', t(el.dataset.tipKey));
    });

    const ver = document.getElementById('brand-version');
    if (ver) ver.textContent = upd.current || upd.currentVersion || '26.3.5';

    const routeSub = document.getElementById('brand-route-sub');
    if (routeSub) routeSub.textContent = ROUTE_META[currentRoute] || ROUTE_META.queue;

    const kbQueue = state.keybinds?.queue || 'R';
    const kbBrowser = state.keybinds?.browser || 'G';
    const kqEl = document.getElementById('keycap-queue');
    const kbEl = document.getElementById('keycap-browser');
    if (kqEl) kqEl.textContent = kbQueue;
    if (kbEl) kbEl.textContent = kbBrowser;

    const hintEl = document.getElementById('footer-hint');
    if (hintEl) hintEl.textContent = `${kbQueue} / ESC ${t('close_label')} · ${kbBrowser} ${t('btn_browser')}`;

    const searchInput = document.getElementById('history-search');
    if (searchInput) searchInput.placeholder = t('history_placeholder');

    const updateCluster = document.getElementById('update-cluster');
    const updateBtn = document.getElementById('btn-update-badge');
    const updateTxt = document.getElementById('update-badge-text');
    const updateBar = document.getElementById('update-progress-bar');
    const updateRel = document.getElementById('btn-update-release');
    if (updateCluster && updateBtn && updateTxt) {
      const status = upd.status || 'IDLE';
      if (upd.available) {
        updateCluster.classList.remove('hidden');
        updateBtn.classList.toggle('is-downloading', status === 'DOWNLOADING' || status === 'VERIFYING');
        updateBtn.classList.toggle('is-ready', status === 'STAGED_READY');
        updateBtn.classList.toggle('is-failed', status === 'FAILED');
        const pct = clamp(Math.round((Number(upd.progress) || 0) * 100), 0, 100);
        if (updateBar) {
          updateBar.style.transform = `scaleX(${(status === 'DOWNLOADING' ? pct / 100 : (status === 'STAGED_READY' ? 1 : 0)).toFixed(3)})`;
        }
        if (status === 'DOWNLOADING') {
          updateTxt.textContent = `${t('update_downloading')} ${pct}%`;
        } else if (status === 'VERIFYING') {
          updateTxt.textContent = t('update_verifying');
        } else if (status === 'STAGED_READY') {
          updateTxt.textContent = t('update_restart_apply');
        } else if (status === 'FAILED') {
          updateTxt.textContent = t('update_failed');
        } else {
          updateTxt.textContent = `NEW ${upd.latest || upd.latestVersion || ''}`.trim();
        }
        if (updateRel) {
          updateRel.classList.toggle('hidden', status !== 'FAILED' && Boolean(upd.canAutoUpdate));
        }
        if (status === 'FAILED' && lastUpdateStatus !== 'FAILED') {
          showToast(upd.error ? `${t('update_failed')}: ${upd.error}` : t('update_failed'), { kind: 'error' });
        }
        lastUpdateStatus = status;
      } else {
        updateCluster.classList.add('hidden');
      }
    }

    if (Number(s.volume) > 0.01) lastVolumeNonZero = Number(s.volume);
    const volSlider = document.getElementById('footer-volume-slider');
    const volLabel = document.getElementById('footer-volume-label');
    if (volSlider && !activeRangeDrag && document.activeElement !== volSlider) {
      volSlider.value = String(volPct);
    }
    updateRangeFill(volSlider);
    if (volLabel) volLabel.textContent = `${volPct}%`;
    updateVolumeIcon(volPct);

    const pillCc = document.getElementById('pill-cc');
    const pillCcTxt = document.getElementById('pill-cc-text');
    if (pillCc && pillCcTxt) {
      pillCc.classList.toggle('is-active', Boolean(s.subtitlesEnabled));
      pillCcTxt.textContent = s.subtitlesEnabled ? 'CC ON' : 'CC OFF';
    }

    const resTxt = document.getElementById('pill-res-text');
    if (resTxt) resTxt.textContent = `${s.browserResolution || 720}p`;

    const fpsTxt = document.getElementById('pill-fps-text');
    if (fpsTxt) fpsTxt.textContent = `${s.browserRefreshRate || 30}fps`;

    const syncBadge = document.getElementById('footer-sync-badge');
    const syncText = document.getElementById('footer-sync-text');
    if (syncBadge && syncText) {
      syncBadge.classList.remove('is-warn', 'is-off');
      if (!sync.connected) {
        syncBadge.classList.add('is-off');
        syncText.textContent = 'OFFLINE';
      } else if (!sync.screensReceived || (sync.screenCount || 0) === 0) {
        syncBadge.classList.add('is-warn');
        syncText.textContent = 'WAIT';
      } else {
        syncText.textContent = `SYNC ${sync.activeScreenCount ?? 0}/${sync.screenCount ?? 0}`;
      }
    }
  }

  function updateVolumeIcon(pct) {
    const icon = document.getElementById('vol-icon');
    if (!icon) return;
    if (pct <= 0) {
      icon.innerHTML = `<path d="M3 7.5h3.5L11 4v12l-4.5-3.5H3z" fill="currentColor"/><path d="M13.5 8l4 4m0-4l-4 4" stroke="currentColor" stroke-width="1.8" stroke-linecap="square"/>`;
    } else if (pct < 50) {
      icon.innerHTML = `<path d="M3 7.5h3.5L11 4v12l-4.5-3.5H3z" fill="currentColor"/><path d="M13.8 7.5a3.5 3.5 0 0 1 0 5" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="square"/>`;
    } else {
      icon.innerHTML = `<path d="M3 7.5h3.5L11 4v12l-4.5-3.5H3z" fill="currentColor"/><path d="M13.5 7.2a4 4 0 0 1 0 5.6M15.8 5a7 7 0 0 1 0 10" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="square"/>`;
    }
  }

  /* ==========================================================================
     SLIDING TAB INDICATOR & ROUTE SWITCHING
     ========================================================================== */
  function positionTabIndicator() {
    const activeTab = document.querySelector(`.nav-tab[data-route="${currentRoute}"]`);
    const indicator = document.getElementById('nav-indicator');
    const nav = document.getElementById('nav-tabs');
    if (!activeTab || !indicator || !nav) return;
    const navRect = nav.getBoundingClientRect();
    const tabRect = activeTab.getBoundingClientRect();
    const left = tabRect.left - navRect.left;
    const w = Math.max(24, tabRect.width);
    // Pure compositor transform (zero width layout thrash!)
    indicator.style.transform = `translate3d(${left.toFixed(1)}px, 0, 0) scaleX(${w.toFixed(1)})`;
  }

  function navigate(route, isInitial = false) {
    if (!ROUTES.includes(route)) route = 'queue';
    const prevIdx = ROUTES.indexOf(currentRoute);
    const nextIdx = ROUTES.indexOf(route);
    currentRoute = route;
    document.body.dataset.route = route;

    if (activeInputFocused && route !== 'history' && route !== 'theme') {
      if (document.activeElement && typeof document.activeElement.blur === 'function') {
        document.activeElement.blur();
      }
      notifyInputFocus(false);
    }
    closeAllDropdowns();

    document.querySelectorAll('.nav-tab').forEach(btn => {
      const act = btn.dataset.route === route;
      btn.classList.toggle('is-active', act);
      btn.setAttribute('aria-selected', String(act));
    });

    ROUTES.forEach(r => {
      const panel = document.getElementById(`view-${r}`);
      if (!panel) return;
      const act = r === route;
      if (!act) {
        panel.classList.remove('is-active');
        panel.classList.toggle('slide-from-left', ROUTES.indexOf(r) < nextIdx);
      } else {
        panel.classList.remove('slide-from-left');
        if (prevIdx > nextIdx && !isInitial) {
          panel.classList.add('slide-from-left');
          void panel.offsetWidth;
          panel.classList.remove('slide-from-left');
        }
        panel.classList.add('is-active');
      }
    });

    const routeSub = document.getElementById('brand-route-sub');
    if (routeSub) routeSub.textContent = ROUTE_META[route];

    if (route === 'queue') {
      renderNowPlaying(true);
      renderQueue(!isInitial || isNativeBridge());
    } else if (route === 'settings') {
      renderSettings(true);
    } else if (route === 'theme') {
      renderThemeStudio(true);
    } else if (route === 'history') {
      renderHistory(!isInitial || isNativeBridge());
    }

    if (isInitial) {
      // Snap tab indicator synchronously without transition lag
      positionTabIndicator();
    } else {
      requestAnimationFrame(() => positionTabIndicator());
    }
  }

  /* ==========================================================================
     QUEUE ROUTE: NOW PLAYING / STANDBY STAGE + QUEUE LIST
     ========================================================================== */
  function buildEqBarsHtml(count = 10, isStatic = false) {
    const peaks = [0.38, 0.72, 0.56, 0.94, 0.68, 0.85, 0.44, 0.78, 0.62, 0.34];
    let html = '';
    for (let i = 0; i < count; i++) {
      const dur = (0.48 + ((i * 19) % 9) * 0.06).toFixed(2);
      const delay = (-((i * 7) % 11) * 0.09).toFixed(2);
      const min = (0.14 + (i % 3) * 0.05).toFixed(2);
      const max = (0.60 + ((i * 13) % 7) * 0.06).toFixed(2);
      const peak = peaks[i % peaks.length].toFixed(2);
      html += `<span class="eq-bar" style="--dur:${dur}s;--delay:${delay}s;--min:${min};--max:${max};--peak:${peak}"></span>`;
    }
    return html;
  }

  function renderNowPlaying(forceRebuild = false) {
    const host = document.getElementById('now-playing-container');
    if (!host || !state) return;

    const showNp = state.settings?.uiShowNowPlaying !== false;
    host.classList.toggle('is-hidden-pref', !showNp);
    if (!showNp) return;

    const np = state.nowPlaying;
    if (!np) {
      const sync = state.sync || {};
      const sig = `${sync.connected}|${sync.screensReceived}|${sync.screenCount}|${sync.activeScreenCount}|${sync.screenSyncStatus || ''}|${state.locale}`;
      if (!forceRebuild && sig === lastStandbySig && host.querySelector('.standby-card')) return;
      lastStandbySig = sig;
      lastNpVideoSig = '';

      const title = sync.connected ? t('standby_title') : t('standby_title_offline');
      const desc = sync.screenSyncStatus
        ? escapeHtml(sync.screenSyncStatus)
        : (sync.activeScreenCount > 0 ? t('standby_desc_ready') : t('standby_desc'));

      const connCls = sync.connected ? '' : 'is-off';
      const scrCls = (sync.screenCount || 0) > 0 ? '' : 'is-warn';
      const actCls = (sync.activeScreenCount || 0) > 0 ? '' : 'is-warn';

      host.innerHTML = `
        <div class="standby-card">
          <div class="standby-radar" aria-hidden="true">
            <svg viewBox="0 0 80 80">
              <circle cx="40" cy="40" r="34" fill="none" stroke="currentColor" stroke-opacity="0.24" stroke-width="1.5" stroke-dasharray="4 4"/>
              <circle cx="40" cy="40" r="23" fill="none" stroke="currentColor" stroke-opacity="0.4" stroke-width="1.5"/>
              <g class="radar-sweep">
                <path d="M40 40 L40 8 A32 32 0 0 1 68 24 Z" fill="currentColor" fill-opacity="0.22"/>
                <line x1="40" y1="40" x2="40" y2="8" stroke="currentColor" stroke-width="2"/>
              </g>
              <polygon points="36,33 48,40 36,47" fill="currentColor" fill-opacity="0.85"/>
            </svg>
          </div>
          <div class="standby-copy">
            <span class="standby-eyebrow">NO SIGNAL // STANDBY</span>
            <h2 class="standby-title">${escapeHtml(title)}</h2>
            <p class="standby-desc">${desc}</p>
            <div class="standby-telemetry">
              <span class="telemetry-chip ${connCls}"><span class="t-dot"></span>${escapeHtml(sync.connected ? t('sync_connected') : t('sync_disconnected'))}</span>
              <span class="telemetry-chip ${scrCls}"><span class="t-dot"></span>${escapeHtml(t('sync_screens'))} ${Number(sync.screenCount || 0)}</span>
              <span class="telemetry-chip ${actCls}"><span class="t-dot"></span>${escapeHtml(t('sync_active'))} ${Number(sync.activeScreenCount || 0)}</span>
            </div>
          </div>
          <div class="standby-actions">
            <button type="button" class="standby-cta" data-action="resync">
              <svg class="icon-svg icon-spin-target" viewBox="0 0 20 20" aria-hidden="true">
                <path d="M16 10a6 6 0 0 1-10.2 4.3M4 10a6 6 0 0 1 10.2-4.3M14.5 2.5v3.5H11M5.5 17.5V14H9" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="square"/>
              </svg>
              <span>${escapeHtml(t('resync_btn'))}</span>
            </button>
            <button type="button" class="standby-cta standby-cta--ghost" data-action="open-browser">
              <svg class="icon-svg" viewBox="0 0 20 20" aria-hidden="true">
                <path d="M10 4v12M4 10h12" fill="none" stroke="currentColor" stroke-width="1.9"/>
              </svg>
              <span>${escapeHtml(t('open_browser_btn'))}</span>
            </button>
          </div>
        </div>
      `;
      return;
    }

    // Active video mode
    const videoSig = `${np.service}|${np.id}|${np.title}|${np.poster}|${np.thumbnailUrl}|${np.livestream}|${np.owned}|${state.locale}`;
    const needsRebuild = forceRebuild || videoSig !== lastNpVideoSig || !host.querySelector('.hero-stage');

    if (needsRebuild) {
      lastNpVideoSig = videoSig;
      lastStandbySig = '';
      const owned = np.owned !== false;
      const live = Boolean(np.livestream);
      const badgeLabel = live ? 'LIVE' : (np.paused ? t('paused') : t('now_playing'));
      const badgeCls = live ? 'is-live' : (np.paused ? 'is-paused' : '');
      const ownerBadge = owned ? `<span class="owner-badge"><span>${escapeHtml(t('owner'))}</span></span>` : '';

      host.innerHTML = `
        <div class="hero-stage ${np.paused ? 'is-paused' : ''}" id="hero-stage">
          <div class="hero-jacket-wrap">
            <div class="hero-disc" aria-hidden="true">
              <svg viewBox="0 0 120 120">
                <circle cx="60" cy="60" r="54" fill="rgba(0,0,0,0.65)" stroke="var(--accent)" stroke-opacity="0.55" stroke-width="1.5"/>
                <circle cx="60" cy="60" r="44" fill="none" stroke="rgba(255,255,255,0.16)" stroke-width="1" stroke-dasharray="10 6"/>
                <circle cx="60" cy="60" r="34" fill="none" stroke="rgba(255,255,255,0.12)" stroke-width="1"/>
                <path d="M60 12 A48 48 0 0 1 102 36" fill="none" stroke="var(--accent)" stroke-width="3"/>
                <circle cx="60" cy="60" r="14" fill="var(--accent)" fill-opacity="0.88"/>
                <circle cx="60" cy="60" r="5" fill="#0d0e14"/>
              </svg>
            </div>
            <div class="hero-jacket">
              <img id="hero-thumb-img" src="${escapeHtml(sanitizeThumbUrl(np.thumbnailUrl))}" alt="" loading="eager"/>
              <div class="hero-jacket-overlay"></div>
              <span class="hero-live-badge ${badgeCls}" id="hero-live-badge">
                <span class="live-dot"></span>
                <span id="hero-live-badge-text">${escapeHtml(badgeLabel)}</span>
              </span>
              <span class="hero-service-tag">${escapeHtml(np.service || 'VIDEO')}</span>
            </div>
          </div>

          <div class="hero-body">
            <div class="hero-top-row">
              <div class="hero-meta-col">
                <div class="hero-eyebrow">
                  <span>NOW PLAYING // ${escapeHtml(np.service || 'STAGE')}</span>
                  ${ownerBadge}
                  <span class="pb-state-badge hidden" id="hero-pb-state"></span>
                </div>
                <h2 class="hero-title" data-tip="${escapeHtml(np.title || '')}">${escapeHtml(np.title || 'Untitled')}</h2>
                <div class="hero-sub">
                  <span>${escapeHtml(t('by_prefix'))}<strong>${escapeHtml(np.poster || 'Unknown')}</strong></span>
                  <span class="hero-sub-dot"></span>
                  <span class="tabular">${live ? 'LIVE STREAM' : formatTime(np.durationSeconds)}</span>
                </div>
              </div>
              <div class="eq-bars" id="hero-eq" aria-hidden="true">${buildEqBarsHtml(10)}</div>
            </div>

            <div class="seek-wrap">
              <span class="seek-time seek-time--current tabular" id="seek-elapsed">${formatTime(np.elapsedSeconds)}</span>
              <div class="seek-track-area ${(!owned || live) ? 'is-locked' : ''}" id="seek-track-area" ${!owned ? `data-tip="${escapeHtml(t('owner_hint'))}"` : ''}>
                <div class="seek-track">
                  <div class="seek-fill" id="seek-fill"></div>
                  <div class="seek-thumb" id="seek-thumb"></div>
                  <div class="seek-ticks" aria-hidden="true"></div>
                </div>
                <div class="seek-tooltip tabular" id="seek-tooltip"><span id="seek-tooltip-text">0:00</span></div>
              </div>
              <span class="seek-time tabular" id="seek-duration">${live ? 'LIVE' : formatTime(np.durationSeconds)}</span>
            </div>

            <div class="transport-row">
              <div class="transport-group">
                <button type="button" class="deck-btn btn-seek-30" data-playback="seekRel" data-val="-30" ${(!owned || live) ? 'disabled' : ''} data-tip="-30s">-30s</button>
                <button type="button" class="deck-btn" data-playback="seekRel" data-val="-10" ${(!owned || live) ? 'disabled' : ''} data-tip="-10s">-10s</button>
                <button type="button" class="deck-btn deck-btn--play" id="btn-play-pause" data-playback="togglePause" ${!owned ? 'disabled' : ''}>
                  <svg class="icon-svg" id="play-pause-icon" viewBox="0 0 20 20" aria-hidden="true"></svg>
                  <span class="transport-btn-label" id="play-pause-label"></span>
                </button>
                <button type="button" class="deck-btn" data-playback="seekRel" data-val="10" ${(!owned || live) ? 'disabled' : ''} data-tip="+10s">+10s</button>
                <button type="button" class="deck-btn btn-seek-30" data-playback="seekRel" data-val="30" ${(!owned || live) ? 'disabled' : ''} data-tip="+30s">+30s</button>
              </div>
              <div class="transport-group">
                ${!owned ? `<span class="owner-hint">${escapeHtml(t('owner_hint'))}</span>` : ''}
                <button type="button" class="deck-btn" data-action="reload-video" data-tip="${escapeHtml(t('reload_video_tip'))}">
                  <svg class="icon-svg-sm icon-spin-target" viewBox="0 0 16 16" aria-hidden="true">
                    <path d="M13 8a5 5 0 1 1-1.4-3.5M13 2.5v3h-3" fill="none" stroke="currentColor" stroke-width="1.6"/>
                  </svg>
                  <span class="transport-btn-label">${escapeHtml(t('reload_video'))}</span>
                </button>
                <button type="button" class="deck-btn" data-playback="replay" ${!owned ? 'disabled' : ''} data-tip="/replay">
                  <svg class="icon-svg-sm" viewBox="0 0 16 16" aria-hidden="true">
                    <path d="M3 8a5 5 0 1 0 1.4-3.5L2.5 6.4M2.5 3.2v3.2h3.2" fill="none" stroke="currentColor" stroke-width="1.6"/>
                  </svg>
                  <span class="transport-btn-label">${escapeHtml(t('replay'))}</span>
                </button>
                <button type="button" class="deck-btn deck-btn--skip" data-playback="skip" data-tip="/voteskip">
                  <svg class="icon-svg-sm" viewBox="0 0 16 16" aria-hidden="true">
                    <polygon points="2.5,3 9.5,8 2.5,13" fill="currentColor"/>
                    <rect x="11" y="3" width="2.2" height="10" fill="currentColor"/>
                  </svg>
                  <span class="transport-btn-label">${escapeHtml(t('skip'))}</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      `;

      attachThumbFallback(document.getElementById('hero-thumb-img'));
      lastNpDynSig = '';
      measureSeekTrackWidth();
      bindSeekbarEvents(owned && !live);
    }

    updateNowPlayingDynamic(needsRebuild);
  }

  function measureSeekTrackWidth() {
    const area = document.getElementById('seek-track-area');
    seekTrackWidth = area ? area.getBoundingClientRect().width : 0;
  }

  function updateNowPlayingDynamic(force = false) {
    const np = state?.nowPlaying;
    const stage = document.getElementById('hero-stage');
    if (!np || !stage) return;

    const paused = Boolean(np.paused);
    const live = Boolean(np.livestream);
    const dur = Math.max(1, Math.floor(Number(np.durationSeconds) || 0));
    const elapsed = clamp(Math.floor(Number(np.elapsedSeconds) || 0), 0, dur);
    const ratio = isSeeking ? seekHoverRatio : (live ? 1 : elapsed / dur);
    const pbState = np.playbackState || '';
    const pbErr = np.playbackError || '';
    const pbRec = Number(np.recoveryAttempts || 0);
    const sig = `${paused}|${live}|${elapsed}|${dur}|${pbState}|${pbErr}|${pbRec}|${np.softSuspended}|${isSeeking ? ratio.toFixed(4) : ''}|${state.locale}`;
    if (!force && sig === lastNpDynSig) return;

    const prevParts = lastNpDynSig.split('|');
    const stateChanged = force || prevParts[0] !== String(paused) || prevParts[1] !== String(live)
      || prevParts[4] !== pbState || prevParts[5] !== pbErr || prevParts[6] !== String(pbRec)
      || prevParts[7] !== String(np.softSuspended) || prevParts[9] !== String(state.locale);
    lastNpDynSig = sig;

    if (stateChanged) {
      stage.classList.toggle('is-paused', paused);

      const badge = document.getElementById('hero-live-badge');
      const badgeTxt = document.getElementById('hero-live-badge-text');
      if (badge && badgeTxt) {
        badge.classList.remove('is-live', 'is-paused', 'is-buffering', 'is-loading', 'is-error', 'is-suspended');
        if (pbState === 'ERROR') {
          badge.classList.add('is-error');
          badgeTxt.textContent = t('state_error');
        } else if (pbState === 'RECOVERING') {
          badge.classList.add('is-buffering');
          badgeTxt.textContent = t('state_recovering');
        } else if (pbState === 'BUFFERING') {
          badge.classList.add('is-buffering');
          badgeTxt.textContent = t('state_buffering');
        } else if (pbState === 'LOADING') {
          badge.classList.add('is-loading');
          badgeTxt.textContent = t('state_loading');
        } else if (pbState === 'SOFT_SUSPENDED' || np.softSuspended) {
          badge.classList.add('is-suspended');
          badgeTxt.textContent = t('state_suspended');
        } else if (live) {
          badge.classList.add('is-live');
          badgeTxt.textContent = 'LIVE';
        } else if (paused) {
          badge.classList.add('is-paused');
          badgeTxt.textContent = t('paused');
        } else {
          badgeTxt.textContent = t('now_playing');
        }
      }

      const pbBadge = document.getElementById('hero-pb-state');
      if (pbBadge) {
        pbBadge.className = 'pb-state-badge';
        pbBadge.removeAttribute('data-tip');
        if (pbState === 'LOADING') {
          pbBadge.classList.add('is-loading');
          pbBadge.textContent = t('state_loading');
        } else if (pbState === 'BUFFERING') {
          pbBadge.classList.add('is-warn');
          pbBadge.textContent = t('state_buffering');
        } else if (pbState === 'RECOVERING') {
          pbBadge.classList.add('is-warn');
          pbBadge.textContent = pbRec > 0 ? `${t('state_recovering')} (${pbRec})` : t('state_recovering');
        } else if (pbState === 'SOFT_SUSPENDED' || np.softSuspended) {
          pbBadge.classList.add('is-suspended');
          pbBadge.textContent = t('state_suspended');
        } else if (pbState === 'ERROR') {
          pbBadge.classList.add('is-error');
          pbBadge.textContent = t('state_error');
          if (pbErr) pbBadge.setAttribute('data-tip', pbErr);
        } else {
          pbBadge.classList.add('hidden');
        }
      }

      const ppIcon = document.getElementById('play-pause-icon');
      const ppLabel = document.getElementById('play-pause-label');
      if (ppIcon) {
        ppIcon.innerHTML = paused
          ? `<polygon points="6,4 16,10 6,16" fill="currentColor"/>`
          : `<rect x="5" y="4" width="3.6" height="12" fill="currentColor"/><rect x="11.4" y="4" width="3.6" height="12" fill="currentColor"/>`;
      }
      if (ppLabel) {
        ppLabel.textContent = paused ? t('play_label') : t('pause_label');
      }

      const durEl = document.getElementById('seek-duration');
      if (durEl) durEl.textContent = live ? 'LIVE' : formatTime(dur);
    }

    // Surgical compositor-only update (scaleX + translate3d + textContent!)
    const clampedRatio = clamp(ratio, 0, 1);
    const fill = document.getElementById('seek-fill');
    const thumb = document.getElementById('seek-thumb');
    const elapsedEl = document.getElementById('seek-elapsed');
    if (fill) fill.style.transform = `scaleX(${clampedRatio.toFixed(4)})`;
    if (thumb) {
      const w = seekTrackWidth || (thumb.parentElement?.clientWidth || 0);
      if (w > 0) seekTrackWidth = w;
      const xPx = (clampedRatio * seekTrackWidth).toFixed(1);
      thumb.style.setProperty('--thumb-x', `${xPx}px`);
      thumb.style.transform = `translate3d(${xPx}px, -50%, 0) rotate(45deg) scale(${isSeeking ? 1.22 : 0.9})`;
    }
    if (elapsedEl) elapsedEl.textContent = formatTime(isSeeking ? clampedRatio * dur : elapsed);
  }

  function bindSeekbarEvents(interactive) {
    const area = document.getElementById('seek-track-area');
    const tooltip = document.getElementById('seek-tooltip');
    const tooltipText = document.getElementById('seek-tooltip-text');
    if (!area || !interactive) return;

    let cachedRect = null;
    const getRatio = (e) => {
      const rect = cachedRect || area.getBoundingClientRect();
      seekTrackWidth = rect.width;
      return rect.width <= 0 ? 0 : clamp((e.clientX - rect.left) / rect.width, 0, 1);
    };

    const updateTooltip = (ratio) => {
      const dur = Math.max(0, Number(state?.nowPlaying?.durationSeconds) || 0);
      if (tooltip && tooltipText) {
        const xPx = (ratio * (seekTrackWidth || area.clientWidth)).toFixed(1);
        tooltip.style.setProperty('--tip-x', `${xPx}px`);
        tooltipText.textContent = formatTime(ratio * dur);
      }
    };

    area.addEventListener('pointerenter', () => { cachedRect = area.getBoundingClientRect(); seekTrackWidth = cachedRect.width; });
    area.addEventListener('pointerleave', () => { if (!isSeeking) cachedRect = null; });

    area.addEventListener('pointermove', (e) => {
      const r = getRatio(e);
      if (seekRafId) return;
      seekRafId = requestAnimationFrame(() => {
        seekRafId = 0;
        updateTooltip(r);
        if (isSeeking) {
          seekHoverRatio = r;
          updateNowPlayingDynamic(false);
        }
      });
    });

    area.addEventListener('pointerdown', (e) => {
      if (e.button !== 0) return;
      e.preventDefault();
      cachedRect = area.getBoundingClientRect();
      seekTrackWidth = cachedRect.width;
      isSeeking = true;
      document.body.classList.add('is-interacting');
      area.classList.add('is-scrubbing');
      area.setPointerCapture(e.pointerId);
      seekHoverRatio = getRatio(e);
      updateTooltip(seekHoverRatio);
      updateNowPlayingDynamic(false);
    });

    const commitSeek = (e) => {
      if (!isSeeking) return;
      const r = getRatio(e);
      isSeeking = false;
      cachedRect = null;
      document.body.classList.remove('is-interacting');
      area.classList.remove('is-scrubbing');
      const dur = Math.max(0, Number(state?.nowPlaying?.durationSeconds) || 0);
      const targetSec = Math.round(r * dur);
      if (state?.nowPlaying) state.nowPlaying.elapsedSeconds = targetSec;
      rpc('playback', { op: 'seekAbs', value: targetSec });
      updateNowPlayingDynamic(false);
    };

    area.addEventListener('pointerup', commitSeek);
    area.addEventListener('pointercancel', commitSeek);
  }

  function renderQueue(animateStagger = false) {
    const list = document.getElementById('queue-list');
    const countPill = document.getElementById('queue-count-pill');
    const totalPill = document.getElementById('queue-total-pill');
    if (!list || !state) return;

    const q = Array.isArray(state.queue) ? state.queue : [];
    const totalSec = q.reduce((acc, item) => acc + (item.livestream ? 0 : (Number(item.durationSeconds) || 0)), 0);
    if (countPill) countPill.textContent = String(q.length);
    if (totalPill) totalPill.textContent = `${t('total_prefix')}${formatTime(totalSec)}`;

    const sig = q.map(it => `${it.service}:${it.id}:${it.score}:${it.clientState}:${it.owner}:${it.title}`).join('|') + '|' + state.locale;
    if (!animateStagger && sig === lastQueueSig) return;
    lastQueueSig = sig;

    if (q.length === 0) {
      list.innerHTML = `
        <div class="empty-strip">
          <span class="empty-strip-eyebrow">QUEUE // EMPTY</span>
          <div class="empty-strip-title">${escapeHtml(t('queue_empty_title'))}</div>
          <div class="empty-strip-sub">${escapeHtml(t('queue_empty_sub'))}</div>
        </div>
      `;
      return;
    }

    list.innerHTML = q.map((item, idx) => {
      const num = String(idx + 1).padStart(2, '0');
      const score = Number(item.score) || 0;
      const scoreCls = score > 0 ? 'is-pos' : (score < 0 ? 'is-neg' : '');
      const cs = Number(item.clientState) || 0;
      const durText = item.livestream ? 'LIVE' : (item.durationString || formatTime(item.durationSeconds));
      const staggerCls = animateStagger ? 'is-stagger' : '';
      const ownerTag = item.owner ? `<span class="row-chip">${escapeHtml(t('owner'))}</span>` : '';
      const rmBtn = item.owner
        ? `<button type="button" class="icon-action-btn icon-action-btn--danger" data-q-action="remove" data-idx="${idx}" data-tip="${escapeHtml(t('delete_label'))}">
            <svg class="icon-svg-sm" viewBox="0 0 16 16"><path d="M3 4.5h10M6.5 4.5V3h3v1.5M5 4.5l.6 8.5h4.8l.6-8.5" fill="none" stroke="currentColor" stroke-width="1.4"/></svg>
          </button>`
        : '';

      return `
        <div class="queue-row ${staggerCls}" style="--i:${Math.min(idx, 12)}">
          <div class="row-index tabular">${num}</div>
          <div class="row-thumb">
            <img src="${escapeHtml(sanitizeThumbUrl(item.thumbnailUrl))}" alt="" loading="lazy"/>
          </div>
          <div class="row-main">
            <div class="row-title" data-tip="${escapeHtml(item.title || '')}">${escapeHtml(item.title || 'Untitled')}</div>
            <div class="row-meta">
              <span>${escapeHtml(item.poster || 'Unknown')}</span>
              ${ownerTag}
            </div>
          </div>
          <span class="row-duration tabular ${item.livestream ? 'is-live' : ''}">${escapeHtml(durText)}</span>
          <div class="row-controls">
            <div class="vote-group">
              <button type="button" class="vote-btn ${cs === 1 ? 'is-up-active' : ''}" data-q-action="vote" data-vote="1" data-idx="${idx}" data-tip="${escapeHtml(t('vote_up'))}">
                <svg class="icon-svg-sm" viewBox="0 0 16 16"><path d="M8 3.5l4.5 5H9.6v4H6.4v-4H3.5z" fill="currentColor"/></svg>
              </button>
              <span class="vote-score tabular ${scoreCls}">${score}</span>
              <button type="button" class="vote-btn ${cs === -1 ? 'is-down-active' : ''}" data-q-action="vote" data-vote="-1" data-idx="${idx}" data-tip="${escapeHtml(t('vote_down'))}">
                <svg class="icon-svg-sm" viewBox="0 0 16 16"><path d="M8 12.5l4.5-5H9.6v-4H6.4v4H3.5z" fill="currentColor"/></svg>
              </button>
            </div>
            ${rmBtn}
          </div>
        </div>
      `;
    }).join('');

    list.querySelectorAll('img').forEach(attachThumbFallback);
  }

  /* ==========================================================================
     SETTINGS ROUTE
     ========================================================================== */
  function renderFontScaleControl(prefix) {
    const pct = Math.round(clamp(Number(state?.settings?.uiFontScale ?? 1.0), 0.75, 2.00) * 100);
    const chips = [85, 100, 125, 150, 200];
    return `
      <div class="control-stack">
        <div class="font-scale-head">
          <span class="control-label">${escapeHtml(t('font_scale_label'))}</span>
          <div class="scale-chip-group">
            ${chips.map(c => `
              <button type="button" class="scale-chip ${Math.abs(pct - c) <= 2 ? 'is-active' : ''}"
                      data-font-chip="${c}">${c}%</button>
            `).join('')}
            <span class="value-readout tabular" id="readout-fontscale-${prefix}">${pct}%</span>
          </div>
        </div>
        <div class="cinema-range-wrap">
          <input type="range" class="cinema-range" min="75" max="200" step="5" value="${pct}"
                 data-setting-range="uiFontScale" data-scale="0.01" data-readout="readout-fontscale-${prefix}" data-suffix="%"/>
        </div>
      </div>
    `;
  }

  function renderSettings(forceRebuild = false) {
    const host = document.getElementById('settings-container');
    if (!host || !state || !state.settings) return;
    const s = state.settings;
    const choices = state.choices || {};
    const resolutions = choices.resolutions || [240, 360, 480, 720, 1080];
    const refreshRates = choices.refreshRates || [24, 30, 60, 120, 144];
    const audioDistances = choices.audioDistances || [0, 32, 48, 64, 96, 128];
    const langs = choices.browserLanguages || ['ko-KR', 'en-US', 'ja-JP', 'zh-CN'];

    const sig = JSON.stringify({
      loc: state.locale,
      vol: Math.round((s.volume ?? 0.5) * 100),
      fs: Math.round((s.uiFontScale ?? 1.0) * 100),
      ad: s.maxAudioDistance, cc: s.subtitlesEnabled, mt: s.muteWhenAltTabbed, hc: s.hideCrosshair,
      ae: s.ambientEnabled, ai: Math.round((s.ambientIntensity ?? 0.7) * 100), as: Math.round((s.ambientSpread ?? 0.45) * 100), sb: s.ambientSidebars,
      res: s.browserResolution, fps: s.browserRefreshRate, bl: s.browserLanguage,
      hw: s.hardwareAcceleration, ag: s.adguardDns, up: s.checkUpdates,
      bgp: s.backgroundPlayback, uam: s.unfocusedAudioMode, uvs: Math.round((s.unfocusedVolumeScale ?? 0.35) * 100),
      orm: s.outOfRangeMode, daa: s.distanceAudioAttenuation, blf: s.backgroundLowFpsMode, mbb: s.maxBackgroundBrowsers
    });
    if (!forceRebuild && (activeRangeDrag || openDropdownEl || sig === lastSettingsSig) && settingsHydrated) return;
    lastSettingsSig = sig;
    settingsHydrated = true;

    if (activeInputFocused && host.contains(document.activeElement)) {
      notifyInputFocus(false);
    }
    closeAllDropdowns();

    const bounds = state.settingsBounds || {};
    const ambSprMinPct = Math.round((bounds.ambientSpreadMin ?? 0.15) * 100);
    const ambSprMaxPct = Math.round((bounds.ambientSpreadMax ?? 1.0) * 100);
    const maxBgMin = Number(bounds.maxBackgroundBrowsersMin ?? 0);
    const maxBgMax = Number(bounds.maxBackgroundBrowsersMax ?? 8);
    const unfocusedModes = choices.unfocusedAudioModes || ['keep', 'attenuate', 'mute'];
    const outOfRangeModes = choices.outOfRangeModes || ['mute_keep', 'keep', 'stop'];

    const volPct = Math.round(clamp(s.volume ?? 0.5, 0, 1) * 100);
    const ambIntPct = Math.round(clamp(s.ambientIntensity ?? 0.7, 0, 1) * 100);
    const ambSprPct = Math.round(clamp(s.ambientSpread ?? 0.45, ambSprMinPct / 100, ambSprMaxPct / 100) * 100);
    const unfVolPct = Math.round(clamp(s.unfocusedVolumeScale ?? 0.35, 0, 1) * 100);
    const maxBgCount = Math.round(clamp(s.maxBackgroundBrowsers ?? 2, maxBgMin, maxBgMax));

    host.innerHTML = `
      <div class="module-card">
        <div class="module-head">
          <div class="module-head-title">
            <span class="section-slash"></span>
            <span class="module-head-eyebrow">AUDIO</span>
            <h3 class="module-head-ko">${escapeHtml(t('sec_audio'))}</h3>
          </div>
        </div>
        <div class="control-list">
          <div class="control-stack">
            <div class="control-row">
              <span class="control-label">${escapeHtml(t('vol_label'))}</span>
              <span class="value-readout tabular" id="readout-volume">${volPct}%</span>
            </div>
            <div class="cinema-range-wrap">
              <input type="range" class="cinema-range" min="0" max="100" step="1" value="${volPct}"
                     data-setting-range="volume" data-scale="0.01" data-readout="readout-volume" data-suffix="%"/>
            </div>
          </div>

          <div class="control-stack">
            <div class="control-label-wrap">
              <span class="control-label">${escapeHtml(t('dist_label'))}</span>
              <span class="control-hint">${escapeHtml(t('dist_hint'))}</span>
            </div>
            <div class="seg-group">
              ${audioDistances.map(d => `
                <button type="button" class="seg-btn ${Number(s.maxAudioDistance) === d ? 'is-active' : ''}"
                        data-setting-val="maxAudioDistance" data-val="${d}" data-type="number">
                  ${d === 0 ? escapeHtml(t('dist_chunk')) : `${d}m`}
                </button>
              `).join('')}
            </div>
          </div>

          ${renderToggleRow('subtitlesEnabled', t('cc_label'), '', s.subtitlesEnabled)}
          ${renderToggleRow('hideCrosshair', t('crosshair_label'), '', s.hideCrosshair)}
        </div>
      </div>

      <div class="module-card">
        <div class="module-head">
          <div class="module-head-title">
            <span class="section-slash"></span>
            <span class="module-head-eyebrow">AMBIENT</span>
            <h3 class="module-head-ko">${escapeHtml(t('sec_ambient'))}</h3>
          </div>
        </div>
        <div class="control-list">
          ${renderToggleRow('ambientEnabled', t('ambient_label'), '', s.ambientEnabled)}
          <div class="control-stack">
            <div class="control-row">
              <span class="control-label">${escapeHtml(t('ambient_int_label'))}</span>
              <span class="value-readout tabular" id="readout-amb-int">${ambIntPct}%</span>
            </div>
            <div class="cinema-range-wrap">
              <input type="range" class="cinema-range" min="0" max="100" step="1" value="${ambIntPct}"
                     data-setting-range="ambientIntensity" data-scale="0.01" data-readout="readout-amb-int" data-suffix="%"/>
            </div>
          </div>
          <div class="control-stack">
            <div class="control-row">
              <span class="control-label">${escapeHtml(t('ambient_spread_label'))}</span>
              <span class="value-readout tabular" id="readout-amb-spr">${ambSprPct}%</span>
            </div>
            <div class="cinema-range-wrap">
              <input type="range" class="cinema-range" min="${ambSprMinPct}" max="${ambSprMaxPct}" step="1" value="${ambSprPct}"
                     data-setting-range="ambientSpread" data-scale="0.01" data-readout="readout-amb-spr" data-suffix="%"/>
            </div>
          </div>
          ${renderToggleRow('ambientSidebars', t('ambient_side_label'), '', s.ambientSidebars)}
          ${renderFontScaleControl('cfg')}
        </div>
      </div>

      <div class="module-card module-card--wide">
        <div class="module-head">
          <div class="module-head-title">
            <span class="section-slash"></span>
            <span class="module-head-eyebrow">BACKGROUND</span>
            <h3 class="module-head-ko">${escapeHtml(t('sec_background'))}</h3>
          </div>
        </div>
        <div class="control-grid-2">
          ${renderToggleRow('backgroundPlayback', t('bg_playback_label'), t('bg_playback_hint'), s.backgroundPlayback !== false)}
          ${renderToggleRow('distanceAudioAttenuation', t('distance_atten_label'), '', s.distanceAudioAttenuation !== false)}

          <div class="control-stack">
            <div class="control-label-wrap">
              <span class="control-label">${escapeHtml(t('unfocused_mode_label'))}</span>
              <span class="control-hint">${escapeHtml(t('unfocused_mode_hint'))}</span>
            </div>
            <div class="seg-group">
              ${unfocusedModes.map(m => `
                <button type="button" class="seg-btn ${String(s.unfocusedAudioMode || 'keep').toLowerCase() === m ? 'is-active' : ''}"
                        data-setting-val="unfocusedAudioMode" data-val="${escapeHtml(m)}" data-type="string">
                  ${escapeHtml(t('unfocused_mode_' + m))}
                </button>
              `).join('')}
            </div>
          </div>

          <div class="control-stack">
            <span class="control-label">${escapeHtml(t('out_of_range_label'))}</span>
            <div class="seg-group">
              ${outOfRangeModes.map(m => `
                <button type="button" class="seg-btn ${String(s.outOfRangeMode || 'mute_keep').toLowerCase() === m ? 'is-active' : ''}"
                        data-setting-val="outOfRangeMode" data-val="${escapeHtml(m)}" data-type="string">
                  ${escapeHtml(t('out_of_range_' + m))}
                </button>
              `).join('')}
            </div>
          </div>

          <div class="control-stack">
            <div class="control-row">
              <span class="control-label">${escapeHtml(t('unfocused_vol_label'))}</span>
              <span class="value-readout tabular" id="readout-unf-vol">${unfVolPct}%</span>
            </div>
            <div class="cinema-range-wrap">
              <input type="range" class="cinema-range" min="0" max="100" step="1" value="${unfVolPct}"
                     data-setting-range="unfocusedVolumeScale" data-scale="0.01" data-readout="readout-unf-vol" data-suffix="%"/>
            </div>
          </div>

          <div class="control-stack">
            <div class="control-row">
              <span class="control-label">${escapeHtml(t('max_bg_browsers_label'))}</span>
              <span class="value-readout tabular" id="readout-max-bg">${maxBgCount}</span>
            </div>
            <div class="cinema-range-wrap">
              <input type="range" class="cinema-range" min="${maxBgMin}" max="${maxBgMax}" step="1" value="${maxBgCount}"
                     data-setting-range="maxBackgroundBrowsers" data-scale="1" data-readout="readout-max-bg" data-suffix=""/>
            </div>
          </div>

          ${renderToggleRow('backgroundLowFpsMode', t('bg_low_fps_label'), '', Boolean(s.backgroundLowFpsMode))}
        </div>
      </div>

      <div class="module-card module-card--wide">
        <div class="module-head">
          <div class="module-head-title">
            <span class="section-slash"></span>
            <span class="module-head-eyebrow">ENGINE</span>
            <h3 class="module-head-ko">${escapeHtml(t('sec_engine'))}</h3>
          </div>
        </div>
        <div class="control-grid-2">
          <div class="control-stack">
            <span class="control-label">${escapeHtml(t('res_label'))}</span>
            <div class="seg-group">
              ${resolutions.map(r => `
                <button type="button" class="seg-btn ${Number(s.browserResolution) === r ? 'is-active' : ''}"
                        data-setting-val="browserResolution" data-val="${r}" data-type="number">${r}p</button>
              `).join('')}
            </div>
          </div>

          <div class="control-stack">
            <span class="control-label">${escapeHtml(t('fps_label'))}</span>
            <div class="seg-group">
              ${refreshRates.map(f => `
                <button type="button" class="seg-btn ${Number(s.browserRefreshRate) === f ? 'is-active' : ''}"
                        data-setting-val="browserRefreshRate" data-val="${f}" data-type="number">${f}fps</button>
              `).join('')}
            </div>
          </div>

          <div class="control-row">
            <div class="control-label-wrap">
              <span class="control-label">${escapeHtml(t('lang_label'))} <span class="restart-tag">${escapeHtml(t('restart_tag'))}</span></span>
              <span class="control-hint">${escapeHtml(t('lang_hint'))}</span>
            </div>
            <div class="cinema-dropdown" data-dropdown-setting="browserLanguage">
              <button type="button" class="cinema-dropdown-trigger" aria-haspopup="listbox" aria-expanded="false">
                <span class="cinema-dropdown-value">${escapeHtml(s.browserLanguage || 'ko-KR')}</span>
                <svg class="cinema-dropdown-chevron" viewBox="0 0 12 12" aria-hidden="true">
                  <path d="M2.5 4.5L6 8l3.5-3.5" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="square"/>
                </svg>
              </button>
              <div class="cinema-dropdown-menu" role="listbox">
                ${langs.map(l => `
                  <button type="button" role="option" aria-selected="${s.browserLanguage === l}"
                          class="cinema-dropdown-option ${s.browserLanguage === l ? 'is-selected' : ''}"
                          data-dd-value="${escapeHtml(l)}">
                    <span>${escapeHtml(l)}</span>
                    <span class="cinema-dropdown-check" aria-hidden="true">✓</span>
                  </button>
                `).join('')}
              </div>
            </div>
          </div>

          ${renderToggleRow('checkUpdates', t('updates_label'), '', s.checkUpdates)}
          ${renderToggleRow('hardwareAcceleration', t('hwaccel_label'), t('hwaccel_hint'), s.hardwareAcceleration, true)}
          ${renderToggleRow('adguardDns', t('adguard_label'), t('adguard_hint'), s.adguardDns, true)}
        </div>
      </div>
    `;

    host.querySelectorAll('.cinema-range').forEach(updateRangeFill);
    bindFocusEvents(host);
    bindCustomDropdowns(host);
  }

  function bindCustomDropdowns(scope) {
    scope.querySelectorAll('.cinema-dropdown').forEach(dd => {
      const trigger = dd.querySelector('.cinema-dropdown-trigger');
      const menu = dd.querySelector('.cinema-dropdown-menu');
      const valSpan = dd.querySelector('.cinema-dropdown-value');
      const settingKey = dd.dataset.dropdownSetting;
      if (!trigger || !menu) return;

      const positionMenu = () => {
        const dpi = Math.max(0.5, Number(state?.dpiScale) || 1);
        const rect = trigger.getBoundingClientRect();
        const menuH = Math.min(180, menu.scrollHeight || 180);
        const spaceBelow = (window.innerHeight - rect.bottom) / dpi - 8;
        const spaceAbove = rect.top / dpi - 8;
        const openUp = spaceBelow < menuH && spaceAbove > spaceBelow;
        const logicalWidth = Math.max(112, Math.round(rect.width / dpi));
        const maxLeft = Math.max(8, (window.innerWidth / dpi) - logicalWidth - 8);
        menu.style.minWidth = `${logicalWidth}px`;
        menu.style.left = `${Math.max(8, Math.min(maxLeft, Math.round(rect.left / dpi)))}px`;
        menu.style.right = 'auto';
        if (openUp) {
          menu.style.top = 'auto';
          menu.style.bottom = `${Math.round((window.innerHeight - rect.top) / dpi + 4)}px`;
        } else {
          menu.style.bottom = 'auto';
          menu.style.top = `${Math.round((rect.bottom / dpi) + 4)}px`;
        }
      };

      const setOpen = (open) => {
        if (open && openDropdownEl && openDropdownEl !== dd) {
          closeAllDropdowns();
        }
        dd.classList.toggle('is-open', open);
        trigger.setAttribute('aria-expanded', String(open));
        if (open) {
          if (menu.parentElement !== document.body) {
            document.body.appendChild(menu);
          }
          menu.classList.add('is-open');
          positionMenu();
          openDropdownEl = dd;
        } else {
          menu.classList.remove('is-open');
          if (menu.parentElement === document.body) {
            dd.appendChild(menu);
          }
          if (openDropdownEl === dd) openDropdownEl = null;
        }
      };

      const selectOption = (optBtn) => {
        const val = optBtn.dataset.ddValue;
        const prev = state.settings[settingKey];
        state.settings[settingKey] = val;
        if (valSpan) valSpan.textContent = val;
        menu.querySelectorAll('.cinema-dropdown-option').forEach(b => {
          const sel = b === optBtn;
          b.classList.toggle('is-selected', sel);
          b.setAttribute('aria-selected', String(sel));
        });
        setOpen(false);
        rpcSafe('setSetting', { key: settingKey, value: val, save: true }, () => {
          state.settings[settingKey] = prev;
          if (valSpan) valSpan.textContent = prev;
        });
      };

      trigger.addEventListener('click', (e) => {
        e.stopPropagation();
        setOpen(!dd.classList.contains('is-open'));
      });

      trigger.addEventListener('keydown', (e) => {
        if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          if (!dd.classList.contains('is-open')) {
            setOpen(true);
          }
          const sel = menu.querySelector('.cinema-dropdown-option.is-selected') || menu.querySelector('.cinema-dropdown-option');
          sel?.focus();
        } else if (e.key === 'Escape') {
          setOpen(false);
        }
      });

      menu.querySelectorAll('.cinema-dropdown-option').forEach(opt => {
        opt.addEventListener('click', (e) => {
          e.stopPropagation();
          selectOption(opt);
          trigger.focus();
        });
        opt.addEventListener('keydown', (e) => {
          const opts = Array.from(menu.querySelectorAll('.cinema-dropdown-option'));
          const idx = opts.indexOf(opt);
          if (e.key === 'ArrowDown') {
            e.preventDefault();
            opts[(idx + 1) % opts.length]?.focus();
          } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            opts[(idx - 1 + opts.length) % opts.length]?.focus();
          } else if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            selectOption(opt);
            trigger.focus();
          } else if (e.key === 'Escape') {
            e.preventDefault();
            e.stopPropagation();
            setOpen(false);
            trigger.focus();
          }
        });
      });
    });
  }

  function renderToggleChip(key, label, checked) {
    return `
      <button type="button" class="studio-toggle-chip ${checked ? 'is-on' : ''}"
              role="switch" aria-checked="${Boolean(checked)}"
              data-setting-toggle="${escapeHtml(key)}">
        <span>${escapeHtml(label)}</span>
        <span class="studio-toggle-dot" aria-hidden="true"></span>
      </button>
    `;
  }

  function renderToggleRow(key, label, hint, checked, restart = false) {
    return `
      <div class="control-row">
        <div class="control-label-wrap">
          <span class="control-label">
            ${escapeHtml(label)}
            ${restart ? `<span class="restart-tag">${escapeHtml(t('restart_tag'))}</span>` : ''}
          </span>
          ${hint ? `<span class="control-hint">${escapeHtml(hint)}</span>` : ''}
        </div>
        <button type="button" class="toggle-switch ${checked ? 'is-on' : ''}"
                role="switch" aria-checked="${Boolean(checked)}"
                data-setting-toggle="${escapeHtml(key)}"></button>
      </div>
    `;
  }

  /* ==========================================================================
     THEME STUDIO ROUTE
     ========================================================================== */
  function getActiveColorHex() {
    const s = state?.settings || {};
    if (activeColorTarget === 'bg') return s.uiPanelBgColor || '#15131B';
    if (activeColorTarget === 'text') return s.uiTextColor || '#F5F6FA';
    return s.uiAccentColor || '#E63956';
  }

  function getActiveColorKey() {
    if (activeColorTarget === 'bg') return 'uiPanelBgColor';
    if (activeColorTarget === 'text') return 'uiTextColor';
    return 'uiAccentColor';
  }

  function renderThemeStudio(forceRebuild = false) {
    const host = document.getElementById('theme-container');
    if (!host || !state || !state.settings) return;
    const s = state.settings;
    const presets = Array.isArray(state.presets) ? state.presets : [];
    const fonts = state.choices?.fontStyles || ['modern', 'bold', 'large', 'vanilla'];

    const sig = JSON.stringify({
      loc: state.locale, tgt: activeColorTarget,
      th: s.uiTheme, ac: s.uiAccentColor, bg: s.uiPanelBgColor, tx: s.uiTextColor, tm: s.uiTextMode,
      al: s.uiPanelAlpha, rd: s.uiCornerRadius, sw: s.uiScaleWidth, fn: s.uiFontStyle,
      fs: Math.round((s.uiFontScale ?? 1.0) * 100),
      ab: s.uiAccentBar, np: s.uiShowNowPlaying, cm: s.uiCompactMode
    });
    if (!forceRebuild && (activeRangeDrag || hsvDragging || activeInputFocused || sig === lastThemeSig) && themeHydrated) return;
    lastThemeSig = sig;
    themeHydrated = true;

    if (activeInputFocused && host.contains(document.activeElement)) {
      notifyInputFocus(false);
    }

    const bounds = state.settingsBounds || {};
    const radMin = Math.round(bounds.uiCornerRadiusMin ?? 0);
    const radMax = Math.round(bounds.uiCornerRadiusMax ?? 20);
    const widthMinPct = Math.round((bounds.uiScaleWidthMin ?? 0.75) * 100);
    const widthMaxPct = Math.round((bounds.uiScaleWidthMax ?? 1.35) * 100);

    const curHex = parseHex(getActiveColorHex(), '#E63956');
    currentHsv = rgbToHsv(curHex.r, curHex.g, curHex.b);
    const bgLum = luminance(parseHex(s.uiPanelBgColor, '#15131B'));
    const alphaPct = Math.round(clamp(s.uiPanelAlpha ?? 0.9, 0.25, 1) * 100);
    const radiusPx = Math.round(clamp(s.uiCornerRadius ?? 8, radMin, radMax));
    const widthPct = Math.round(clamp(s.uiScaleWidth ?? 1.0, widthMinPct / 100, widthMaxPct / 100) * 100);

    host.innerHTML = `
      <div class="studio-col">
        <div class="studio-card">
          <div class="module-head">
            <div class="module-head-title">
              <span class="section-slash"></span>
              <span class="module-head-eyebrow">PRESETS</span>
              <h3 class="module-head-ko">${escapeHtml(t('studio_presets'))}</h3>
            </div>
            <span class="stat-pill">${escapeHtml((s.uiTheme || 'custom').toUpperCase())}</span>
          </div>
          <div class="preset-grid">
            ${presets.map(p => `
              <button type="button" class="preset-card ${s.uiTheme === p.key ? 'is-active' : ''}" data-preset="${escapeHtml(p.key)}">
                <div class="preset-swatches">
                  <span class="preset-swatch-bg" style="background:${escapeHtml(p.bg)}"></span>
                  <span class="preset-swatch-accent" style="background:${escapeHtml(p.accent)}"></span>
                </div>
                <span class="preset-name">${escapeHtml(presetName(p.key))}</span>
              </button>
            `).join('')}
          </div>
        </div>

        <div class="studio-card">
          <div class="module-head">
            <div class="module-head-title">
              <span class="section-slash"></span>
              <span class="module-head-eyebrow">PREVIEW</span>
              <h3 class="module-head-ko">${escapeHtml(t('studio_preview'))}</h3>
            </div>
            <span class="live-preview-mode" id="live-preview-mode-badge">${bgLum > 0.42 ? 'LIGHT GLASS' : 'DARK GLASS'}</span>
          </div>
          <div class="live-preview">
            <div class="live-preview-accent-rail"></div>
            <div class="live-preview-top">
              <div>
                <div class="live-preview-title">DJMAX // CinemaMod Deck</div>
                <div class="live-preview-sub">${escapeHtml(t('studio_preview_sub'))}</div>
              </div>
              <div class="eq-bars eq-bars--mini eq-bars--static" aria-hidden="true">${buildEqBarsHtml(8, true)}</div>
            </div>
            <div class="live-preview-body">
              <span class="stat-pill tabular">${alphaPct}% · ${radiusPx === 0 ? t('studio_radius_sharp') : radiusPx + 'px'} · ${widthPct}%</span>
              <span class="live-preview-btn"><span>${escapeHtml(t('studio_preview_btn'))}</span></span>
            </div>
          </div>
          <div class="studio-actions">
            <button type="button" class="studio-action-btn" data-action="reset-pos">${escapeHtml(t('studio_center_reset'))}</button>
            <button type="button" class="studio-action-btn studio-action-btn--danger" data-action="reset-theme">${escapeHtml(t('studio_reset_all'))}</button>
          </div>
        </div>
      </div>

      <div class="studio-col">
        <div class="studio-card">
          <div class="module-head">
            <div class="module-head-title">
              <span class="section-slash"></span>
              <span class="module-head-eyebrow">COLOR</span>
              <h3 class="module-head-ko">${escapeHtml(t('studio_colors'))}</h3>
            </div>
          </div>

          <div class="color-target-tabs">
            <button type="button" class="seg-btn ${activeColorTarget === 'accent' ? 'is-active' : ''}" data-color-target="accent">${escapeHtml(t('studio_target_accent'))}</button>
            <button type="button" class="seg-btn ${activeColorTarget === 'bg' ? 'is-active' : ''}" data-color-target="bg">${escapeHtml(t('studio_target_bg'))}</button>
            <button type="button" class="seg-btn ${activeColorTarget === 'text' ? 'is-active' : ''}" data-color-target="text">${escapeHtml(t('studio_target_text'))}</button>
          </div>

          ${activeColorTarget === 'text' ? renderToggleRow('__autoContrast', t('studio_auto_contrast'), '', s.uiTextMode !== 'custom') : ''}

          <div class="color-input-bar">
            <span id="studio-color-chip" class="color-swatch-chip" style="background:${curHex.hex}" aria-hidden="true"></span>
            <input type="text" id="studio-hex-input" class="hex-input tabular" value="${curHex.hex}" maxlength="7" spellcheck="false" autocomplete="off"/>
          </div>

          <div class="hsv-picker" id="studio-hsv-picker">
            <div class="hsv-sv-pad" id="hsv-sv-pad" style="background-color:hsl(${currentHsv.h.toFixed(1)}, 100%, 50%)">
              <div class="hsv-sv-white"></div>
              <div class="hsv-sv-black"></div>
              <div class="hsv-sv-thumb" id="hsv-sv-thumb" style="left:${(currentHsv.s * 100).toFixed(1)}%;top:${((1 - currentHsv.v) * 100).toFixed(1)}%"></div>
            </div>
            <div class="cinema-range-wrap hsv-hue-wrap">
              <input type="range" id="hsv-hue-slider" class="hsv-hue-range" min="0" max="360" step="1" value="${Math.round(currentHsv.h)}" aria-label="Hue"/>
            </div>
            <div class="color-swatches-row">
              <span class="color-swatches-label">${escapeHtml(t('color_swatches'))}</span>
              <div class="color-swatches-grid">
                ${COLOR_SWATCHES.map(hex => `
                  <button type="button" class="swatch-btn ${curHex.hex === hex ? 'is-active' : ''}" data-swatch-hex="${hex}" style="background:${hex}" data-tip="${hex}" aria-label="${hex}"></button>
                `).join('')}
              </div>
            </div>
          </div>

          <div class="rgb-sliders">
            <div class="rgb-row">
              <span class="rgb-tag rgb-tag--r">R</span>
              <input type="range" class="cinema-range" min="0" max="255" step="1" value="${curHex.r}" data-rgb="r"/>
              <span class="value-readout tabular" id="rgb-val-r">${curHex.r}</span>
            </div>
            <div class="rgb-row">
              <span class="rgb-tag rgb-tag--g">G</span>
              <input type="range" class="cinema-range" min="0" max="255" step="1" value="${curHex.g}" data-rgb="g"/>
              <span class="value-readout tabular" id="rgb-val-g">${curHex.g}</span>
            </div>
            <div class="rgb-row">
              <span class="rgb-tag rgb-tag--b">B</span>
              <input type="range" class="cinema-range" min="0" max="255" step="1" value="${curHex.b}" data-rgb="b"/>
              <span class="value-readout tabular" id="rgb-val-b">${curHex.b}</span>
            </div>
          </div>
        </div>

        <div class="studio-card">
          <div class="module-head">
            <div class="module-head-title">
              <span class="section-slash"></span>
              <span class="module-head-eyebrow">LAYOUT</span>
              <h3 class="module-head-ko">${escapeHtml(t('studio_surface'))}</h3>
            </div>
          </div>

          <div class="control-stack">
            <div class="control-row">
              <span class="control-label">${escapeHtml(t('studio_opacity'))}</span>
              <span class="value-readout tabular" id="readout-opacity">${alphaPct}%</span>
            </div>
            <div class="cinema-range-wrap">
              <input type="range" class="cinema-range" min="25" max="100" step="1" value="${alphaPct}"
                     data-setting-range="uiPanelAlpha" data-scale="0.01" data-readout="readout-opacity" data-suffix="%"/>
            </div>
          </div>

          <div class="control-stack">
            <div class="control-row">
              <span class="control-label">${escapeHtml(t('studio_radius'))}</span>
              <span class="value-readout tabular" id="readout-radius">${radiusPx === 0 ? escapeHtml(t('studio_radius_sharp')) : `${radiusPx}px`}</span>
            </div>
            <div class="cinema-range-wrap">
              <input type="range" class="cinema-range" min="${radMin}" max="${radMax}" step="1" value="${radiusPx}"
                     data-setting-range="uiCornerRadius" data-scale="1" data-readout="readout-radius" data-suffix="px"/>
            </div>
          </div>

          <div class="control-stack">
            <div class="control-row">
              <span class="control-label">${escapeHtml(t('studio_width'))}</span>
              <span class="value-readout tabular" id="readout-scalew">${widthPct}%</span>
            </div>
            <div class="cinema-range-wrap">
              <input type="range" class="cinema-range" min="${widthMinPct}" max="${widthMaxPct}" step="1" value="${widthPct}"
                     data-setting-range="uiScaleWidth" data-scale="0.01" data-readout="readout-scalew" data-suffix="%"/>
            </div>
          </div>

          ${renderFontScaleControl('studio')}

          <div class="control-stack">
            <span class="control-label">${escapeHtml(t('studio_font'))}</span>
            <div class="seg-group">
              ${fonts.map(f => `
                <button type="button" class="seg-btn ${s.uiFontStyle === f ? 'is-active' : ''}"
                        data-setting-val="uiFontStyle" data-val="${escapeHtml(f)}" data-type="string">${escapeHtml(fontName(f))}</button>
              `).join('')}
            </div>
          </div>

          <div class="studio-toggles-grid">
            ${renderToggleChip('uiAccentBar', t('studio_accent_bar'), s.uiAccentBar !== false)}
            ${renderToggleChip('uiShowNowPlaying', t('studio_show_np'), s.uiShowNowPlaying !== false)}
            ${renderToggleChip('uiCompactMode', t('studio_compact'), Boolean(s.uiCompactMode))}
          </div>
        </div>
      </div>
    `;

    host.querySelectorAll('.cinema-range').forEach(updateRangeFill);
    bindFocusEvents(host);
    bindColorControls(host);
  }

  function bindColorControls(host) {
    const chipEl = host.querySelector('#studio-color-chip');
    const hexInput = host.querySelector('#studio-hex-input');
    const svPad = host.querySelector('#hsv-sv-pad');
    const svThumb = host.querySelector('#hsv-sv-thumb');
    const hueSlider = host.querySelector('#hsv-hue-slider');

    const syncHsvUi = (parsed) => {
      if (svPad) svPad.style.backgroundColor = `hsl(${currentHsv.h.toFixed(1)}, 100%, 50%)`;
      if (svThumb) {
        svThumb.style.left = `${(currentHsv.s * 100).toFixed(1)}%`;
        svThumb.style.top = `${((1 - currentHsv.v) * 100).toFixed(1)}%`;
      }
      if (hueSlider && document.activeElement !== hueSlider) {
        hueSlider.value = String(Math.round(currentHsv.h));
      }
      host.querySelectorAll('.swatch-btn').forEach(btn => {
        btn.classList.toggle('is-active', btn.dataset.swatchHex === parsed.hex);
      });
    };

    const commitColor = (hex, save, keepHsv = false) => {
      const key = getActiveColorKey();
      const prev = state.settings[key];
      const parsed = parseHex(hex);
      if (!keepHsv) {
        currentHsv = rgbToHsv(parsed.r, parsed.g, parsed.b);
      }
      state.settings[key] = parsed.hex;
      if (activeColorTarget === 'text') {
        state.settings.uiTextMode = 'custom';
        rpcSafe('setSetting', { key: 'uiTextMode', value: 'custom', save });
      }
      state.settings.uiTheme = 'custom';
      applyTheme();
      if (chipEl) chipEl.style.background = parsed.hex;
      if (hexInput && document.activeElement !== hexInput) hexInput.value = parsed.hex;
      syncHsvUi(parsed);
      ['r', 'g', 'b'].forEach(ch => {
        const valEl = host.querySelector(`#rgb-val-${ch}`);
        const slEl = host.querySelector(`input[data-rgb="${ch}"]`);
        if (valEl) valEl.textContent = String(parsed[ch]);
        if (slEl && document.activeElement !== slEl) {
          slEl.value = String(parsed[ch]);
          updateRangeFill(slEl);
        }
      });
      rpcSafe('setSetting', { key, value: parsed.hex, save }, () => {
        state.settings[key] = prev;
        applyTheme();
      });
    };

    if (svPad) {
      const applySvPointer = (e, save) => {
        const rect = svPad.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) return;
        currentHsv.s = clamp((e.clientX - rect.left) / rect.width, 0, 1);
        currentHsv.v = 1 - clamp((e.clientY - rect.top) / rect.height, 0, 1);
        commitColor(hsvToHex(currentHsv.h, currentHsv.s, currentHsv.v), save, true);
      };
      svPad.addEventListener('pointerdown', (e) => {
        if (e.button !== 0) return;
        e.preventDefault();
        hsvDragging = true;
        activeRangeDrag = true;
        document.body.classList.add('is-interacting');
        svPad.setPointerCapture(e.pointerId);
        applySvPointer(e, false);
      });
      svPad.addEventListener('pointermove', (e) => {
        if (!hsvDragging) return;
        applySvPointer(e, false);
      });
      const endSv = (e) => {
        if (!hsvDragging) return;
        hsvDragging = false;
        activeRangeDrag = false;
        document.body.classList.remove('is-interacting');
        applySvPointer(e, true);
      };
      svPad.addEventListener('pointerup', endSv);
      svPad.addEventListener('pointercancel', endSv);
    }

    if (hueSlider) {
      hueSlider.addEventListener('pointerdown', () => { activeRangeDrag = true; hsvDragging = true; });
      hueSlider.addEventListener('input', () => {
        currentHsv.h = Number(hueSlider.value) || 0;
        commitColor(hsvToHex(currentHsv.h, currentHsv.s, currentHsv.v), false, true);
      });
      hueSlider.addEventListener('change', () => {
        hsvDragging = false;
        activeRangeDrag = false;
        currentHsv.h = Number(hueSlider.value) || 0;
        commitColor(hsvToHex(currentHsv.h, currentHsv.s, currentHsv.v), true, true);
      });
    }

    host.querySelectorAll('.swatch-btn').forEach(btn => {
      btn.addEventListener('click', () => {
        commitColor(btn.dataset.swatchHex, true, false);
      });
    });

    if (hexInput) {
      hexInput.addEventListener('input', () => {
        const v = hexInput.value.trim();
        if (/^#?[0-9a-fA-F]{6}$/.test(v)) {
          commitColor(v, false, false);
        }
      });
      hexInput.addEventListener('change', () => {
        const parsed = parseHex(hexInput.value, getActiveColorHex());
        hexInput.value = parsed.hex;
        commitColor(parsed.hex, true, false);
      });
    }

    host.querySelectorAll('input[data-rgb]').forEach(sl => {
      const getRgbHex = () => {
        const r = Number(host.querySelector('input[data-rgb="r"]')?.value || 0);
        const g = Number(host.querySelector('input[data-rgb="g"]')?.value || 0);
        const b = Number(host.querySelector('input[data-rgb="b"]')?.value || 0);
        return rgbToHex(r, g, b);
      };
      sl.addEventListener('pointerdown', () => { activeRangeDrag = true; });
      sl.addEventListener('input', () => {
        updateRangeFill(sl);
        commitColor(getRgbHex(), false, false);
      });
      sl.addEventListener('change', () => {
        activeRangeDrag = false;
        commitColor(getRgbHex(), true, false);
      });
    });
  }

  /* ==========================================================================
     HISTORY ROUTE
     ========================================================================== */
  function renderHistory(animateStagger = false) {
    const list = document.getElementById('history-list');
    const countPill = document.getElementById('history-count-pill');
    const clearBtn = document.getElementById('history-search-clear');
    if (!list || !state) return;

    const all = Array.isArray(state.history) ? state.history : [];
    const q = historyQuery.trim().toLowerCase();
    const filtered = q
      ? all.filter(it =>
          String(it.title || '').toLowerCase().includes(q) ||
          String(it.poster || '').toLowerCase().includes(q))
      : all;

    if (countPill) countPill.textContent = q ? `${filtered.length}/${all.length}` : String(all.length);
    if (clearBtn) clearBtn.classList.toggle('hidden', q.length === 0);

    const sig = q + '|' + filtered.map(it => `${it.service}:${it.id}:${it.timesRequested}:${it.lastRequested}`).join('|') + '|' + state.locale;
    if (!animateStagger && sig === lastHistorySig) return;
    lastHistorySig = sig;

    if (filtered.length === 0) {
      list.innerHTML = `
        <div class="empty-strip">
          <span class="empty-strip-eyebrow">ARCHIVE // ${q ? 'NO MATCH' : 'EMPTY'}</span>
          <div class="empty-strip-title">${escapeHtml(q ? t('history_nomatch') : t('history_empty_title'))}</div>
          <div class="empty-strip-sub">${escapeHtml(q ? `"${historyQuery}"` : t('history_empty_sub'))}</div>
        </div>
      `;
      return;
    }

    list.innerHTML = filtered.map((item, idx) => {
      const staggerCls = animateStagger ? 'is-stagger' : '';
      return `
        <div class="history-row ${staggerCls}" style="--i:${Math.min(idx, 12)}">
          <div class="row-thumb">
            <img src="${escapeHtml(sanitizeThumbUrl(item.thumbnailUrl))}" alt="" loading="lazy"/>
          </div>
          <div class="row-main">
            <div class="row-title" data-tip="${escapeHtml(item.title || '')}">${escapeHtml(item.title || 'Untitled')}</div>
            <div class="row-meta">
              <span>${escapeHtml(item.poster || 'Unknown')}</span>
              <span class="row-chip tabular">${Number(item.timesRequested || 1)}${escapeHtml(t('history_times'))}</span>
              <span>${escapeHtml(formatRelativeTime(item.lastRequested))}</span>
            </div>
          </div>
          <span class="row-duration tabular">${formatTime(item.durationSeconds)}</span>
          <div class="row-controls">
            <button type="button" class="history-btn" data-h-action="request" data-service="${escapeHtml(item.service)}" data-id="${escapeHtml(item.id)}" data-tip="${escapeHtml(t('history_rerequest'))}">
              <svg class="icon-svg-sm" viewBox="0 0 16 16"><path d="M8 3v10M3 8h10" fill="none" stroke="currentColor" stroke-width="1.8"/></svg>
              <span class="history-btn-label">${escapeHtml(t('history_rerequest'))}</span>
            </button>
            <button type="button" class="icon-action-btn icon-action-btn--danger" data-h-action="delete" data-service="${escapeHtml(item.service)}" data-id="${escapeHtml(item.id)}" data-tip="${escapeHtml(t('delete_label'))}">
              <svg class="icon-svg-sm" viewBox="0 0 16 16"><path d="M3 4.5h10M6.5 4.5V3h3v1.5M5 4.5l.6 8.5h4.8l.6-8.5" fill="none" stroke="currentColor" stroke-width="1.4"/></svg>
            </button>
          </div>
        </div>
      `;
    }).join('');

    list.querySelectorAll('img').forEach(attachThumbFallback);
  }

  /* ==========================================================================
     EVENT DELEGATION & INTERACTIONS
     ========================================================================== */
  function bindFocusEvents(scope) {
    scope.querySelectorAll('input[type="text"], input[type="search"], select').forEach(el => {
      if (el.dataset.focusBound) return;
      el.dataset.focusBound = '1';
      el.addEventListener('focus', () => notifyInputFocus(true));
      el.addEventListener('blur', () => notifyInputFocus(false));
    });
  }

  function bindGlobalEvents() {
    // Nav tabs
    document.getElementById('nav-tabs')?.addEventListener('click', (e) => {
      const tab = e.target.closest('.nav-tab');
      if (!tab) return;
      navigate(tab.dataset.route);
    });

    // Global action buttons (delegate)
    document.addEventListener('click', (e) => {
      if (openDropdownEl && !e.target.closest('.cinema-dropdown') && !e.target.closest('.cinema-dropdown-menu')) {
        closeAllDropdowns();
      }
      // Top/global data-action
      const actEl = e.target.closest('[data-action]');
      if (actEl) {
        const action = actEl.dataset.action;
        if (action === 'close') {
          rpcSafe('close');
          if (!isNativeBridge()) window.__cinemaHide();
        } else if (action === 'open-browser') {
          rpcSafe('openBrowser');
          if (!isNativeBridge()) showToast(t('toast_browser_preview'));
        } else if (action === 'open-update') {
          rpcSafe('openUpdate');
        } else if (action === 'update-click') {
          const upd = state?.update || {};
          const st = upd.status || 'IDLE';
          if (upd.canAutoUpdate) {
            if (st === 'STAGED_READY') {
              rpcSafe('restartToApplyUpdate');
            } else if (st === 'IDLE' || st === 'FAILED') {
              rpcSafe('startAutoUpdate');
              showToast(t('toast_update_started'));
            }
          } else {
            rpcSafe('openUpdate');
          }
        } else if (action === 'reload-video') {
          actEl.classList.add('is-spinning');
          rpcSafe('reloadVideo').finally(() => {
            setTimeout(() => actEl.classList.remove('is-spinning'), 650);
          });
          showToast(t('toast_reload_video'));
        } else if (action === 'resync') {
          actEl.classList.add('is-spinning');
          rpcSafe('resyncScreens').finally(() => {
            setTimeout(() => actEl.classList.remove('is-spinning'), 750);
          });
          showToast(t('toast_resync'));
        } else if (action === 'reset-pos') {
          state.settings.uiOffsetX = 0;
          state.settings.uiOffsetY = 0;
          applyTheme();
          rpcSafe('dragOffset', { x: 0, y: 0, save: true });
          showToast(t('toast_reset_pos'));
        } else if (action === 'reset-theme') {
          rpcSafe('resetTheme');
          if (!isNativeBridge()) {
            const p = state.presets.find(x => x.key === 'teto') || state.presets[0];
            Object.assign(state.settings, {
              uiTheme: p.key, uiAccentColor: p.accent, uiPanelBgColor: p.bg, uiPanelAlpha: p.alpha,
              uiTextMode: 'auto', uiCornerRadius: 8, uiScaleWidth: 1.0, uiFontStyle: 'modern',
              uiFontScale: 1.0,
              uiAccentBar: true, uiShowNowPlaying: true, uiCompactMode: false, uiOffsetX: 0, uiOffsetY: 0
            });
            applyTheme(true);
            renderThemeStudio(true);
          }
          showToast(t('toast_reset_theme'));
        } else if (action === 'toggle-mute') {
          const prev = Number(state.settings.volume || 0);
          const next = prev > 0.01 ? 0 : (lastVolumeNonZero || 0.5);
          state.settings.volume = next;
          syncChrome();
          rpcSafe('setSetting', { key: 'volume', value: next, save: true }, () => {
            state.settings.volume = prev;
            syncChrome();
          });
        } else if (action === 'toggle-cc') {
          const prev = Boolean(state.settings.subtitlesEnabled);
          const next = !prev;
          state.settings.subtitlesEnabled = next;
          syncChrome();
          rpcSafe('setSetting', { key: 'subtitlesEnabled', value: next, save: true }, () => {
            state.settings.subtitlesEnabled = prev;
            syncChrome();
          });
        } else if (action === 'cycle-res' || action === 'cycle-fps') {
          const isRes = action === 'cycle-res';
          const key = isRes ? 'browserResolution' : 'browserRefreshRate';
          const arr = isRes ? (state.choices?.resolutions || [240, 360, 480, 720, 1080]) : (state.choices?.refreshRates || [24, 30, 60, 120, 144]);
          const prev = Number(state.settings[key]);
          const idx = arr.indexOf(prev);
          const next = arr[(idx + 1) % arr.length];
          state.settings[key] = next;
          syncChrome();
          rpcSafe('setSetting', { key, value: next, save: true }, () => {
            state.settings[key] = prev;
            syncChrome();
          }).then((res) => {
            if (!res || res.ok !== false) {
              showToast(t('apply_on_close_msg'), {
                actionLabel: t('apply_now_btn'),
                onAction: () => {
                  rpcSafe('applySettingsNow');
                  showToast(t('toast_applied_now'));
                }
              });
            }
          });
        }
        return;
      }

      // Playback controls
      const pbEl = e.target.closest('[data-playback]');
      if (pbEl && !pbEl.disabled) {
        const op = pbEl.dataset.playback;
        const val = Number(pbEl.dataset.val || 0);
        if (op === 'togglePause' && state?.nowPlaying) {
          const prev = Boolean(state.nowPlaying.paused);
          state.nowPlaying.paused = !prev;
          updateNowPlayingDynamic();
          rpcSafe('playback', { op: 'togglePause' }, () => {
            state.nowPlaying.paused = prev;
            updateNowPlayingDynamic();
          });
        } else if (op === 'seekRel' && state?.nowPlaying) {
          const prev = Number(state.nowPlaying.elapsedSeconds) || 0;
          const dur = Math.max(0, Number(state.nowPlaying.durationSeconds) || 0);
          state.nowPlaying.elapsedSeconds = clamp(prev + val, 0, dur);
          updateNowPlayingDynamic();
          rpcSafe('playback', { op: 'seekRel', value: val }, () => {
            state.nowPlaying.elapsedSeconds = prev;
            updateNowPlayingDynamic();
          });
        } else if (op === 'replay') {
          const prev = Number(state?.nowPlaying?.elapsedSeconds) || 0;
          if (state?.nowPlaying) state.nowPlaying.elapsedSeconds = 0;
          updateNowPlayingDynamic();
          rpcSafe('playback', { op: 'replay' }, () => {
            if (state?.nowPlaying) state.nowPlaying.elapsedSeconds = prev;
            updateNowPlayingDynamic();
          }).then((res) => {
            if (!res || res.ok !== false) showToast(t('toast_replay'));
          });
        } else if (op === 'skip') {
          rpcSafe('playback', { op: 'skip' }).then((res) => {
            if (!res || res.ok !== false) showToast(t('toast_skip'));
          });
        }
        return;
      }

      // Queue row controls
      const qEl = e.target.closest('[data-q-action]');
      if (qEl) {
        const idx = Number(qEl.dataset.idx);
        const item = state?.queue?.[idx];
        if (!item) return;
        const act = qEl.dataset.qAction;
        if (act === 'vote') {
          const vote = Number(qEl.dataset.vote);
          const prevScore = Number(item.score) || 0;
          const prevCs = Number(item.clientState) || 0;
          if (item.clientState === vote) {
            item.score -= vote;
            item.clientState = 0;
          } else {
            item.score += (vote - prevCs);
            item.clientState = vote;
          }
          renderQueue(false);
          rpcSafe('queueVote', { service: item.service, id: item.id, vote }, () => {
            item.score = prevScore;
            item.clientState = prevCs;
            renderQueue(false);
          });
        } else if (act === 'remove') {
          const snapshot = state.queue.slice();
          state.queue.splice(idx, 1);
          renderQueue(false);
          rpcSafe('queueRemove', { service: item.service, id: item.id }, () => {
            state.queue = snapshot;
            renderQueue(false);
          });
        }
        return;
      }

      // History row controls
      const hEl = e.target.closest('[data-h-action]');
      if (hEl) {
        const { hAction, service, id } = hEl.dataset;
        if (hAction === 'request') {
          rpcSafe('historyRequest', { service, id }).then((res) => {
            if (!res || res.ok !== false) showToast(t('toast_rerequest'));
          });
        } else if (hAction === 'delete') {
          const snapshot = (state.history || []).slice();
          state.history = snapshot.filter(it => !(it.service === service && it.id === id));
          renderHistory(false);
          rpcSafe('historyDelete', { service, id }, () => {
            state.history = snapshot;
            renderHistory(false);
          });
        }
        return;
      }

      // Setting toggles
      const tog = e.target.closest('[data-setting-toggle]');
      if (tog) {
        const key = tog.dataset.settingToggle;
        if (key === '__autoContrast') {
          const isAutoNow = state.settings.uiTextMode !== 'custom';
          const prevMode = state.settings.uiTextMode;
          const nextMode = isAutoNow ? 'custom' : 'auto';
          state.settings.uiTextMode = nextMode;
          tog.classList.toggle('is-on', nextMode === 'auto');
          applyTheme();
          rpcSafe('setSetting', { key: 'uiTextMode', value: nextMode, save: true }, () => {
            state.settings.uiTextMode = prevMode;
            tog.classList.toggle('is-on', prevMode !== 'custom');
            applyTheme();
          });
          return;
        }
        const prevVal = Boolean(state.settings[key]);
        const nextVal = !prevVal;
        state.settings[key] = nextVal;
        tog.classList.toggle('is-on', nextVal);
        tog.setAttribute('aria-checked', String(nextVal));
        const prevUnfocused = state.settings.unfocusedAudioMode;
        const prevAltMute = state.settings.muteWhenAltTabbed;
        if (key === 'backgroundPlayback' && nextVal && String(state.settings.unfocusedAudioMode || '').toLowerCase() === 'mute') {
          state.settings.unfocusedAudioMode = 'keep';
          state.settings.muteWhenAltTabbed = false;
          document.querySelectorAll('[data-setting-val="unfocusedAudioMode"]').forEach(b => {
            b.classList.toggle('is-active', b.dataset.val === 'keep');
          });
        }
        if (key.startsWith('ui')) applyTheme();
        syncChrome();
        rpcSafe('setSetting', { key, value: nextVal, save: true }, () => {
          state.settings[key] = prevVal;
          state.settings.unfocusedAudioMode = prevUnfocused;
          state.settings.muteWhenAltTabbed = prevAltMute;
          tog.classList.toggle('is-on', prevVal);
          tog.setAttribute('aria-checked', String(prevVal));
          if (key === 'backgroundPlayback') {
            document.querySelectorAll('[data-setting-val="unfocusedAudioMode"]').forEach(b => {
              b.classList.toggle('is-active', b.dataset.val === String(prevUnfocused || 'keep').toLowerCase());
            });
          }
          if (key.startsWith('ui')) applyTheme();
          syncChrome();
        });
        return;
      }

      // Segmented setting buttons
      const seg = e.target.closest('[data-setting-val]');
      if (seg) {
        const key = seg.dataset.settingVal;
        const val = seg.dataset.type === 'number' ? Number(seg.dataset.val) : seg.dataset.val;
        const prevVal = state.settings[key];
        const parent = seg.closest('.seg-group');
        const prevBtn = parent?.querySelector('.seg-btn.is-active');
        state.settings[key] = val;
        parent?.querySelectorAll('.seg-btn').forEach(b => b.classList.toggle('is-active', b === seg));
        if (key.startsWith('ui')) applyTheme();
        syncChrome();
        rpcSafe('setSetting', { key, value: val, save: true }, () => {
          state.settings[key] = prevVal;
          parent?.querySelectorAll('.seg-btn').forEach(b => b.classList.toggle('is-active', b === prevBtn));
          if (key.startsWith('ui')) applyTheme();
          syncChrome();
        }).then((res) => {
          if ((key === 'browserResolution' || key === 'browserRefreshRate') && (!res || res.ok !== false)) {
            showToast(t('apply_on_close_msg'), {
              actionLabel: t('apply_now_btn'),
              onAction: () => {
                rpcSafe('applySettingsNow');
                showToast(t('toast_applied_now'));
              }
            });
          }
        });
        return;
      }

      // Theme presets
      const pre = e.target.closest('[data-preset]');
      if (pre) {
        const key = pre.dataset.preset;
        const p = (state.presets || []).find(x => x.key === key);
        if (p) {
          state.settings.uiTheme = p.key;
          state.settings.uiAccentColor = p.accent;
          state.settings.uiPanelBgColor = p.bg;
          state.settings.uiPanelAlpha = p.alpha;
          state.settings.uiTextMode = 'auto';
          applyTheme();
          renderThemeStudio(true);
          rpc('applyPreset', { preset: key });
        }
        return;
      }

      // Font scale quick preset chips
      const chip = e.target.closest('[data-font-chip]');
      if (chip) {
        const pct = clamp(Number(chip.dataset.fontChip) || 100, 75, 200);
        const val = Number((pct / 100).toFixed(2));
        state.settings.uiFontScale = val;
        document.querySelectorAll('[data-font-chip]').forEach(b => {
          b.classList.toggle('is-active', Math.abs(Number(b.dataset.fontChip) - pct) <= 2);
        });
        document.querySelectorAll('input[data-setting-range="uiFontScale"]').forEach(sl => {
          sl.value = String(pct);
          updateRangeFill(sl);
        });
        document.querySelectorAll('[id^="readout-fontscale-"]').forEach(rd => {
          rd.textContent = `${pct}%`;
        });
        applyTheme(false);
        rpc('setSetting', { key: 'uiFontScale', value: val, save: true });
        return;
      }

      // Color target switcher
      const ct = e.target.closest('[data-color-target]');
      if (ct) {
        activeColorTarget = ct.dataset.colorTarget;
        renderThemeStudio(true);
      }
    });

    // Range sliders (rAF coalesced + instant 1:1 tracking)
    document.addEventListener('pointerdown', (e) => {
      if (e.target.matches('input[type="range"]')) {
        activeRangeDrag = true;
        document.body.classList.add('is-interacting');
      }
    });
    const clearAllInteractions = () => {
      activeRangeDrag = false;
      isSeeking = false;
      hsvDragging = false;
      if (isDraggingShell) {
        if (dragRafId) { cancelAnimationFrame(dragRafId); dragRafId = 0; }
        isDraggingShell = false;
        document.getElementById('cinema-shell')?.classList.remove('is-dragging');
        if (dragThrottleTimer) {
          clearTimeout(dragThrottleTimer);
          dragThrottleTimer = null;
        }
      }
      document.body.classList.remove('is-interacting');
      closeAllDropdowns();
    };
    window.addEventListener('pointerup', () => {
      activeRangeDrag = false;
      hsvDragging = false;
      document.body.classList.remove('is-interacting');
    });
    document.addEventListener('pointercancel', clearAllInteractions);
    window.addEventListener('blur', () => {
      clearAllInteractions();
      if (activeInputFocused) {
        notifyInputFocus(false);
      }
    });

    const flushRangeInput = () => {
      rangeRafId = 0;
      const ev = pendingRangeEvent;
      pendingRangeEvent = null;
      if (!ev) return;
      const { el, key, raw, val, scale } = ev;
      if (el.id === 'footer-volume-slider') {
        state.settings.volume = raw / 100;
        updateRangeFill(el);
        const lbl = document.getElementById('footer-volume-label');
        if (lbl) lbl.textContent = `${raw}%`;
        updateVolumeIcon(raw);
        rpc('setSetting', { key: 'volume', value: raw / 100, save: false });
        return;
      }
      state.settings[key] = val;
      updateRangeFill(el);
      if (key === 'uiFontScale') {
        document.querySelectorAll('[data-font-chip]').forEach(b => {
          b.classList.toggle('is-active', Math.abs(Number(b.dataset.fontChip) - raw) <= 2);
        });
        document.querySelectorAll('[id^="readout-fontscale-"]').forEach(rd => { rd.textContent = `${raw}%`; });
      } else {
        const rd = document.getElementById(el.dataset.readout);
        if (rd) {
          rd.textContent = (key === 'uiCornerRadius' && raw === 0)
            ? t('studio_radius_sharp')
            : `${raw}${el.dataset.suffix || ''}`;
        }
      }
      if (key === 'volume') syncChrome(false);
      if (key.startsWith('ui')) applyTheme(false);
      rpc('setSetting', { key, value: val, save: false });
    };

    document.addEventListener('input', (e) => {
      const el = e.target;
      if (el.id === 'footer-volume-slider') {
        pendingRangeEvent = { el, key: 'volume', raw: Number(el.value), val: Number(el.value) / 100, scale: 0.01 };
        if (!rangeRafId) rangeRafId = requestAnimationFrame(flushRangeInput);
        return;
      }
      if (el.matches('input[data-setting-range]')) {
        const key = el.dataset.settingRange;
        const scale = Number(el.dataset.scale || 1);
        const raw = Number(el.value);
        const val = scale === 1 ? raw : Number((raw * scale).toFixed(2));
        pendingRangeEvent = { el, key, raw, val, scale };
        if (!rangeRafId) rangeRafId = requestAnimationFrame(flushRangeInput);
      }
    });

    document.addEventListener('change', (e) => {
      const el = e.target;
      if (rangeRafId) { cancelAnimationFrame(rangeRafId); flushRangeInput(); }
      if (el.id === 'footer-volume-slider') {
        activeRangeDrag = false;
        document.body.classList.remove('is-interacting');
        rpc('setSetting', { key: 'volume', value: Number(el.value) / 100, save: true });
        return;
      }
      if (el.matches('input[data-setting-range]')) {
        activeRangeDrag = false;
        document.body.classList.remove('is-interacting');
        const key = el.dataset.settingRange;
        const scale = Number(el.dataset.scale || 1);
        const raw = Number(el.value);
        const val = scale === 1 ? raw : Number((raw * scale).toFixed(2));
        state.settings[key] = val;
        rpc('setSetting', { key, value: val, save: true });
        return;
      }
      if (el.matches('select[data-setting-select]')) {
        const key = el.dataset.settingSelect;
        state.settings[key] = el.value;
        rpc('setSetting', { key, value: el.value, save: true });
      }
    });

    // History search input
    const searchEl = document.getElementById('history-search');
    const clearEl = document.getElementById('history-search-clear');
    if (searchEl) {
      bindFocusEvents(searchEl.parentElement);
      searchEl.addEventListener('input', () => {
        historyQuery = searchEl.value;
        renderHistory(false);
      });
    }
    if (clearEl && searchEl) {
      clearEl.addEventListener('click', () => {
        historyQuery = '';
        searchEl.value = '';
        renderHistory(false);
        searchEl.focus();
      });
    }

    // Draggable header (cached bounds + rAF coalescing — zero forced reflow!)
    const header = document.getElementById('shell-header');
    const shell = document.getElementById('cinema-shell');
    if (header && shell) {
      header.addEventListener('pointerdown', (e) => {
        if (e.button !== 0) return;
        if (e.target.closest('button, nav, input, select, .nav-tab')) return;
        isDraggingShell = true;
        shell.classList.add('is-dragging');
        const rect = shell.getBoundingClientRect();
        dragMaxX = Math.max(0, Math.floor((window.innerWidth - rect.width) / 2) - 8);
        dragMaxY = Math.max(0, Math.floor((window.innerHeight - rect.height) / 2) - 8);
        dragStartX = e.clientX;
        dragStartY = e.clientY;
        dragBaseOffsetX = Number(state?.settings?.uiOffsetX) || 0;
        dragBaseOffsetY = Number(state?.settings?.uiOffsetY) || 0;
        header.setPointerCapture(e.pointerId);
      });

      const applyDragFrame = () => {
        dragRafId = 0;
        const cx = clamp(Math.round(dragPendingX), -dragMaxX, dragMaxX);
        const cy = clamp(Math.round(dragPendingY), -dragMaxY, dragMaxY);
        document.documentElement.style.setProperty('--offset-x', `${cx}px`);
        document.documentElement.style.setProperty('--offset-y', `${cy}px`);
        state.settings.uiOffsetX = cx;
        state.settings.uiOffsetY = cy;
        document.getElementById('btn-center-reset')?.classList.toggle('hidden', Math.abs(cx) < 2 && Math.abs(cy) < 2);
      };

      header.addEventListener('pointermove', (e) => {
        if (!isDraggingShell) return;
        dragPendingX = dragBaseOffsetX + (e.clientX - dragStartX);
        dragPendingY = dragBaseOffsetY + (e.clientY - dragStartY);
        if (!dragRafId) dragRafId = requestAnimationFrame(applyDragFrame);
        if (!dragThrottleTimer) {
          dragThrottleTimer = setTimeout(() => {
            dragThrottleTimer = null;
            rpc('dragOffset', { x: state.settings.uiOffsetX, y: state.settings.uiOffsetY, save: false });
          }, 50);
        }
      });

      const endDrag = () => {
        if (!isDraggingShell) return;
        if (dragRafId) { cancelAnimationFrame(dragRafId); applyDragFrame(); }
        isDraggingShell = false;
        shell.classList.remove('is-dragging');
        if (dragThrottleTimer) {
          clearTimeout(dragThrottleTimer);
          dragThrottleTimer = null;
        }
        rpc('dragOffset', { x: state.settings.uiOffsetX, y: state.settings.uiOffsetY, save: true });
      };

      header.addEventListener('pointerup', endDrag);
      header.addEventListener('pointercancel', endDrag);
    }

    // Responsive tab indicator + cached seek width + clamp offset on resize
    window.addEventListener('resize', () => {
      closeAllDropdowns();
      positionTabIndicator();
      measureSeekTrackWidth();
      if (state?.settings) {
        applyClampedOffset(Number(state.settings.uiOffsetX) || 0, Number(state.settings.uiOffsetY) || 0);
      }
      updateNowPlayingDynamic(true);
    });
    document.getElementById('view-settings')?.addEventListener('scroll', () => {
      if (openDropdownEl) closeAllDropdowns();
    }, { passive: true });

    // Escape blurs focused input even under native JCEF bridge; number shortcuts are preview-only
    window.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && (activeInputFocused || document.activeElement?.matches?.('input, select, textarea'))) {
        e.preventDefault();
        if (document.activeElement && typeof document.activeElement.blur === 'function') {
          document.activeElement.blur();
        }
        notifyInputFocus(false);
        return;
      }
      if (activeInputFocused || isNativeBridge()) return;
      if (e.key === '1') navigate('queue');
      if (e.key === '2') navigate('settings');
      if (e.key === '3') navigate('theme');
      if (e.key === '4') navigate('history');
      if (e.key === 'Escape') window.__cinemaHide();
    });
  }

  /* ==========================================================================
     LIFECYCLE HOOKS (Called by Java CinemaUiBridge)
     ========================================================================== */
  function hydrateState(incoming, force = false) {
    if (!incoming || typeof incoming !== 'object') return;
    state = incoming;
    applyTheme();
    syncChrome();

    if (currentRoute === 'queue') {
      renderNowPlaying(force);
      renderQueue(force);
    } else if (currentRoute === 'settings') {
      renderSettings(force);
    } else if (currentRoute === 'theme') {
      renderThemeStudio(force);
    } else if (currentRoute === 'history') {
      renderHistory(force);
    }
  }

  window.__cinemaOpen = function (route, stateObj) {
    if (hideTimer) {
      clearTimeout(hideTimer);
      hideTimer = null;
    }
    const targetRoute = ROUTES.includes(route) ? route : (stateObj?.route || 'queue');
    state = stateObj || state || createMockState();
    currentRoute = targetRoute;
    isOpen = true;

    const shell = document.getElementById('cinema-shell');
    const backdrop = document.getElementById('stage-backdrop');
    if (backdrop) backdrop.classList.remove('is-hidden');
    if (shell) {
      shell.classList.remove('is-hidden', 'is-exiting', 'is-entering');
      if (isNativeBridge()) {
        void shell.offsetWidth;
        shell.classList.add('is-entering');
        const clearEnter = () => shell.classList.remove('is-entering');
        shell.addEventListener('animationend', clearEnter, { once: true });
        setTimeout(clearEnter, 420);
      } else {
        // Standalone instant preview / SW screenshot stability
        const params = new URLSearchParams(window.location.search);
        if (params.get('anim') === '1') {
          void shell.offsetWidth;
          shell.classList.add('is-entering');
          setTimeout(() => shell.classList.remove('is-entering'), 420);
        }
      }
    }

    document.body.classList.add('is-instant');
    applyTheme(true);
    syncChrome(true);
    navigate(targetRoute, true);
    void document.body.offsetWidth;
    requestAnimationFrame(() => {
      positionTabIndicator();
      measureSeekTrackWidth();
      updateNowPlayingDynamic(true);
      document.body.classList.remove('is-instant');
    });
  };

  window.__cinemaPush = function (stateObj) {
    if (!stateObj) return;
    // Never overwrite user's active drag offset
    if (isDraggingShell && state?.settings && stateObj.settings) {
      stateObj.settings.uiOffsetX = state.settings.uiOffsetX;
      stateObj.settings.uiOffsetY = state.settings.uiOffsetY;
    }
    // Preserve active volume drag value
    if (activeRangeDrag && state?.settings && stateObj.settings) {
      stateObj.settings.volume = state.settings.volume;
    }
    hydrateState(stateObj, false);
  };

  window.__cinemaHide = function () {
    isOpen = false;
    closeAllDropdowns();
    if (activeInputFocused) {
      if (document.activeElement && typeof document.activeElement.blur === 'function') {
        document.activeElement.blur();
      }
      notifyInputFocus(false);
    }
    const shell = document.getElementById('cinema-shell');
    const backdrop = document.getElementById('stage-backdrop');
    if (backdrop) backdrop.classList.add('is-hidden');
    if (shell) {
      shell.classList.remove('is-entering');
      shell.classList.add('is-exiting');
      if (hideTimer) clearTimeout(hideTimer);
      hideTimer = setTimeout(() => {
        if (!isOpen) {
          shell.classList.remove('is-exiting');
          shell.classList.add('is-hidden');
        }
      }, 190);
    }
  };

  /* ==========================================================================
     STANDALONE PREVIEW / MOCK MODE (Auto-enabled when window.cinemaQuery absent)
     ========================================================================== */
  function createMockState() {
    const params = new URLSearchParams(window.location.search);
    const route = params.get('route') || 'queue';
    const themeKey = params.get('theme') || 'teto';
    const isEmpty = params.get('empty') === '1';
    const isEmptyQueue = params.get('emptyQueue') === '1';
    const isPaused = params.get('paused') === '1';
    const isOwned = params.get('owned') !== '0';
    const isCompact = params.get('compact') === '1';
    const locale = params.get('locale') || 'ko_kr';
    const radiusParam = params.get('radius');
    const fontScaleParam = params.get('fontScale');

    const presets = [
      { key: 'teto', bg: '#15131B', accent: '#E63956', alpha: 0.90 },
      { key: 'obsidian', bg: '#0C0E13', accent: '#E2E8F0', alpha: 0.92 },
      { key: 'neo', bg: '#0F172A', accent: '#3B82F6', alpha: 0.90 },
      { key: 'peach', bg: '#F5C68C', accent: '#D95F28', alpha: 0.86 },
      { key: 'emerald', bg: '#0E1A16', accent: '#10B981', alpha: 0.90 },
      { key: 'violet', bg: '#161124', accent: '#9B5DE5', alpha: 0.90 },
      { key: 'sakura', bg: '#FFF0F5', accent: '#EC6B9E', alpha: 0.88 },
      { key: 'light', bg: '#F1F5F9', accent: '#2563EB', alpha: 0.92 }
    ];
    const preset = presets.find(p => p.key === themeKey) || presets[0];

    const makeMockThumb = (title, c1, c2) => {
      const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 320 180">
        <defs><linearGradient id="bg" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="${c1}"/><stop offset="100%" stop-color="${c2}"/></linearGradient></defs>
        <rect width="320" height="180" fill="url(#bg)"/>
        <polygon points="0,180 120,0 210,0 90,180" fill="rgba(255,255,255,0.08)"/>
        <circle cx="245" cy="88" r="52" fill="none" stroke="rgba(255,255,255,0.22)" stroke-width="2"/>
        <circle cx="245" cy="88" r="24" fill="rgba(255,255,255,0.18)"/>
        <rect x="22" y="128" width="90" height="4" fill="#fff"/>
        <text x="22" y="152" fill="#fff" font-family="sans-serif" font-size="14" font-weight="800" letter-spacing="1.5">${title}</text>
      </svg>`;
      return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
    };

    return {
      route,
      locale,
      dpiScale: 1.0,
      keybinds: { queue: 'R', browser: 'G' },
      update: {
        available: true,
        latest: '26.3.6',
        latestVersion: '26.3.6',
        current: '26.3.5',
        currentVersion: '26.3.5',
        releaseUrl: 'https://github.com/tuptop16-ux/CinemaMod-Fabric-26.3/releases',
        canAutoUpdate: true,
        status: 'IDLE',
        progress: 0,
        downloadedBytes: 0,
        totalBytes: 0,
        error: '',
        assetName: ''
      },
      sync: {
        connected: true,
        screensReceived: true,
        screenCount: 2,
        activeScreenCount: isEmpty ? 0 : 1,
        cinemaServerActive: true,
        screenSyncStatus: isEmpty ? 'Screen detected, no video loaded.' : ''
      },
      nowPlaying: isEmpty ? null : {
        service: 'YOUTUBE',
        id: 'RW7sGVMXctc',
        title: 'DJMAX RESPECT V — GLORY DAY (Extended Festival Mix) [4K 60FPS]',
        poster: 'TetoDJ',
        thumbnailUrl: makeMockThumb('GLORY DAY // MV', preset.accent, '#10121c'),
        durationSeconds: 268,
        elapsedSeconds: 94,
        livestream: false,
        paused: isPaused,
        owned: isOwned,
        playbackState: isPaused ? 'PAUSED' : 'PLAYING',
        playbackError: '',
        recoveryAttempts: 0,
        softSuspended: false
      },
      queue: isEmptyQueue ? [] : [
        {
          service: 'YOUTUBE', id: 'q01',
          title: '카사네 테토 (Kasane Teto SV) — 테토리스 (Tetoris) Official MV',
          poster: 'SaruGuest',
          thumbnailUrl: makeMockThumb('TETORIS // 01', '#C81E4C', '#181422'),
          durationSeconds: 184, durationString: '3:04', livestream: false,
          score: 5, clientState: 1, owner: true
        },
        {
          service: 'YOUTUBE', id: 'q02',
          title: 'NIGHT TRAVELER — Midnight Neon Live Session [TOKYO]',
          poster: 'NeoCube',
          thumbnailUrl: makeMockThumb('NEON LIVE // 02', '#2563EB', '#0F172A'),
          durationSeconds: 242, durationString: '4:02', livestream: false,
          score: 3, clientState: 0, owner: false
        },
        {
          service: 'YOUTUBE', id: 'q03',
          title: 'Lo-Fi Minecraft Cinema Radio — 24/7 Chill Beats to Build To',
          poster: 'BuilderKim',
          thumbnailUrl: makeMockThumb('CHILL RADIO', '#059669', '#0B1A16'),
          durationSeconds: 0, durationString: 'LIVE', livestream: true,
          score: 1, clientState: 0, owner: false
        },
        {
          service: 'YOUTUBE', id: 'q04',
          title: 'OBLIVION ~Rockin\' Night Style~ (DJMAX V CLEAR PASS)',
          poster: 'RhythmLab',
          thumbnailUrl: makeMockThumb('OBLIVION // 04', '#7C3AED', '#130E24'),
          durationSeconds: 198, durationString: '3:18', livestream: false,
          score: -1, clientState: -1, owner: false
        }
      ],
      history: [
        {
          service: 'YOUTUBE', id: 'h01',
          title: 'DJMAX RESPECT V — 바람에게 부탁해 (Ask to Wind Live Mix)',
          poster: 'TetoDJ',
          thumbnailUrl: makeMockThumb('ASK TO WIND', '#E63956', '#16111F'),
          durationSeconds: 226, lastRequested: Date.now() - 180000, timesRequested: 7
        },
        {
          service: 'YOUTUBE', id: 'h02',
          title: 'YOASOBI — アイドル (Idol) Official Music Video',
          poster: 'SaruGuest',
          thumbnailUrl: makeMockThumb('IDOL // MV', '#EC4899', '#1D1226'),
          durationSeconds: 214, lastRequested: Date.now() - 1900000, timesRequested: 4
        },
        {
          service: 'YOUTUBE', id: 'h03',
          title: 'DECO*27 — 모니터링 (Monitoring) feat. 初音ミク',
          poster: 'NeoCube',
          thumbnailUrl: makeMockThumb('MONITORING', '#10B981', '#0D1E1A'),
          durationSeconds: 178, lastRequested: Date.now() - 9500000, timesRequested: 2
        }
      ],
      settings: {
        volume: 0.62,
        muteWhenAltTabbed: false,
        hideCrosshair: true,
        browserResolution: 1080,
        browserRefreshRate: 60,
        ambientEnabled: true,
        ambientIntensity: 0.72,
        ambientSpread: 0.45,
        ambientSidebars: true,
        hardwareAcceleration: false,
        adguardDns: true,
        subtitlesEnabled: true,
        browserLanguage: 'ko-KR',
        maxAudioDistance: 64,
        backgroundPlayback: true,
        unfocusedAudioMode: 'keep',
        unfocusedVolumeScale: 0.35,
        outOfRangeMode: 'mute_keep',
        distanceAudioAttenuation: true,
        backgroundLowFpsMode: true,
        maxBackgroundBrowsers: 2,
        checkUpdates: true,
        uiTheme: preset.key,
        uiAccentColor: preset.accent,
        uiPanelBgColor: preset.bg,
        uiPanelAlpha: preset.alpha,
        uiShowNowPlaying: params.get('showNp') !== '0',
        uiCompactMode: isCompact,
        uiFontStyle: params.get('font') || 'modern',
        uiFontScale: fontScaleParam !== null ? clamp(Number(fontScaleParam), 0.75, 2.00) : 1.0,
        uiCornerRadius: radiusParam !== null ? Number(radiusParam) : 0,
        uiTextMode: 'auto',
        uiTextColor: '#F5F6FA',
        uiScaleWidth: 1.0,
        uiAccentBar: true,
        uiOffsetX: 0,
        uiOffsetY: 0
      },
      settingsBounds: {
        ambientSpreadMin: 0.15,
        ambientSpreadMax: 1.0,
        uiCornerRadiusMin: 0,
        uiCornerRadiusMax: 20,
        uiScaleWidthMin: 0.75,
        uiScaleWidthMax: 1.35,
        maxBackgroundBrowsersMin: 0,
        maxBackgroundBrowsersMax: 8
      },
      presets,
      choices: {
        resolutions: [240, 360, 480, 720, 1080],
        refreshRates: [24, 30, 60, 120, 144],
        audioDistances: [0, 32, 48, 64, 96, 128],
        browserLanguages: ['ko-KR', 'en-US', 'ja-JP', 'zh-CN', 'zh-TW', 'de-DE', 'es-ES', 'fr-FR', 'pt-BR', 'ru-RU'],
        fontStyles: ['modern', 'bold', 'large', 'vanilla'],
        unfocusedAudioModes: ['keep', 'attenuate', 'mute'],
        outOfRangeModes: ['mute_keep', 'keep', 'stop']
      }
    };
  }

  /* Boot */
  document.addEventListener('DOMContentLoaded', () => {
    bindGlobalEvents();
    if (!isNativeBridge()) {
      const params = new URLSearchParams(window.location.search);
      if (params.get('bg') === 'mc') {
        document.body.classList.add('preview-mc-bg');
      }
      const mock = createMockState();
      window.__cinemaOpen(mock.route, mock);
      // Simulate subtle live playback timer tick in preview mode
      setInterval(() => {
        if (!isOpen || isSeeking || !state?.nowPlaying || state.nowPlaying.paused || state.nowPlaying.livestream) return;
        const dur = Number(state.nowPlaying.durationSeconds) || 1;
        state.nowPlaying.elapsedSeconds = (Number(state.nowPlaying.elapsedSeconds) + 1) % dur;
        updateNowPlayingDynamic();
      }, 1000);
    }
  });
})();
