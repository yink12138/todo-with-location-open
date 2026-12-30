# B 模块对接说明

日期：2026-10-23。页面、通知与定位共用 `Store`，修改经 `AppJobs.IO` 串行执行。A 可替换 `app.html`，保留以下协议。

## 页面调用

`NearbyNative.snapshot()` 返回状态 JSON；`NearbyNative.command(JSON字符串)` 异步执行。状态走 `window.receiveNative(state)`，提示走 `window.showMessage(text)`；`window.commandDone(action, ok)` 只是命令提交结果，定位启动及搜索以实际回调为准。

- `saveTask`：`task={id?, revision?, title, kind:fixed, alertMode?:both|sound|vibrate|notification, place?}`。地点有名称、地址、坐标和 `system:WGS84|GCJ02`，仅接受已选定的具体地点；编辑带当前版本。旧 category 任务保留，但须选店并以 fixed 保存。新建省略 alertMode 时复制当前默认，旧客户端编辑省略时保留原值；空串或无效值不接受。
- `taskAction`：`{id, revision, op:complete|delete}`，版本不符不执行。
- `tracking`：`{enabled:true|false}`，从可见 Activity 授权后启动；暂停停止位置、任务通知和当前持续提醒。
- `current`：前台单次取点，可选 `{fresh:true}` 清除应用位置并跳过历史位置，仅接受本次请求后采集的新样本；`window.receivePlace(place)` 返回；`window.locationProgress(text,pending)` 显示等待/精度不足/超时并控制按钮。无需先有任务或位置会话。
- `search`：`{keyword,city,requestId}`，回调 `window.receiveSearch(requestId,places,type,detail)`，按请求编号处理。
- `saveKey`：`{key,consent:true}`；`clearKey` 撤回地图能力；状态不读回 Key。
- `refreshNearby`：前台取点后手动刷新；仅由新建/编辑页主动发起，不要求位置会话，仍受 Key、有效位置、30 秒间隔和单请求限制。
- `testNotification / stopAlarm`：测试最长 30 秒提醒 / 停止本次提醒，不完成任务。测试只需通知授权。
- `alertMode`：`{mode:both|sound|vibrate}` 修改默认方式；不覆盖已独立设置的待办或中断其当前提醒。`pickTone / pickAudio / defaultTone` 选择系统闹钟铃声 / 音频文件 / 恢复默认，配置只保存在本机。
- `notificationSettings`：打开通知显示设置；持续音效由应用内设置控制。
- `settings`：打开本应用系统设置。

## 状态

- `sessionStatus`：OFF / WAIT_PERMISSION / WAIT_LOCATION / RUNNING。
- `mapStatus`：NOT_CONFIGURED / WAIT_LOCATION / LOADING / READY / EMPTY / STALE / ERROR。
- `needsPlaceSelection` 标记旧版 category 待办，需要用户明确选店，期间不监测。
- 任务 `alertMode` 保存独立方式，旧任务无该值时为空；`effectiveAlertMode` 是解析默认方式后的实际值。仅通知不启动持续铃声/震动。
- `wanted` 是用户开关，`tracking` 是实际服务状态；中断后可重新开启。
- 固定地点任务附 `distanceMetres / distanceFixTime`，为同坐标系的有效当前位置到目标的直线距离；无有效位置或转换时为 null / 0。
- `nearbyBusy / nearbyRetryAfterSeconds`：手动查找状态和剩余间隔；`mapSearchRequests` 是本进程向 SDK 提交的搜索次数，不代表底层 HTTP 次数或账单。
- `alert`：方式、铃声名称、30 秒时长、闹钟音量、勿扰状态；`alarm`：本次 active/preview/playing/vibrationRequested/remainingSeconds/error。`vibrationRequested` 只表示已请求，不能当作电机实际执行或体感确认。
- 附 `reason / mapError / lastFixTime / accuracy / tasks / places / cache`。地图失败不影响仍可用的 GPS 固定地点。

## 数据与通知

- 标题编辑提升版本、保留到访和冷却；地点/地点类型改变重建基线；仅改提醒方式保留到访和冷却，保留最近自动提醒时间。
- `Store.complete(context,id,revision)` 是页面与通知共用的幂等入口；`Store.delete` 同样校验版本。
- 通知 tag 为 taskId，Intent data 含任务/版本；旧按钮不操作或撤掉新版本通知。
- 位置事件先保存 PENDING，再通知并标为 SUBMITTED；失败仅在证据仍新鲜、条件满足时重试同一标识，否则丢弃。
- 暂停/删除/配置变化使相关事件或候选请求失效。搜索写回前复核 Key 和请求代次；没有自动搜索，候选只供前台选店；保存时复制为独立固定目标。
- 无账号、服务器或完整轨迹；运行位置仅在内存，不恢复磁盘旧位置作新事件依据。

- 实际到达在现有 TrackingService 中播放持续提醒；无位置会话的前台测试使用 PreviewAlarmService。铃声循环、每秒请求一次 700 毫秒震动，最多 30 秒；停止、任务配置变化、完成、删除及暂停均释放资源。

- 后台只使用系统定位、本地坐标换算与规则比较，无 POI 查询。Coordinates 使用官方 SDK 工具，不初始化在线搜索、不要求搜索 Key，但保留服务同意检查。
