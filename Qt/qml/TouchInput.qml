import QtQuick

// 触摸拖动 → 滚轮：列表与弹层的滚动在桌面吃滚轮事件，触摸端把拖动换算成同一条通路，
// 不给场景另开一套手势语义。
// 紧凑竖屏布局（iOS / Android）统一使用移动端手势分段：主场景 3D 区域与底部槽位列表各自接收拖动，
// 可滚动弹层与详情页支持 1:1 跟手滚动与惯性滑行；封面查看页（viewer）让位给单指旋转与双指捏合缩放。
Item {
    id: root
    required property var stage
    required property var backend
    width: stage.width
    height: stage.height

    readonly property real dragThreshold: Math.max(8, 5 * root.stage.stageScale)
    readonly property string pageScopeKey: (root.backend.state.modal || "") + ":" + (root.backend.state.mode || "") + ":" + (root.backend.state.lyricsMode ? "L" : "") + (root.backend.state.commentsMode ? "C" : "")
    onPageScopeKeyChanged: stopInertia()

    property real inertiaVelocity: 0
    property real inertiaAnchorX: 0
    property real inertiaAnchorY: 0
    property real lastDragSampleMs: 0

    function stopInertia() {
        inertiaAnim.stop();
        inertiaVelocity = 0;
    }

    function recordVelocity(deltaY) {
        const now = Date.now();
        const dt = now - lastDragSampleMs;
        lastDragSampleMs = now;
        if (dt > 0 && dt < 120) {
            const instant = deltaY / dt;
            inertiaVelocity = inertiaVelocity * 0.45 + instant * 0.55;
        } else {
            inertiaVelocity = 0;
        }
    }

    function launchInertia(x, y) {
        if (root.backend.state.reduced || root.backend.state.viewer) {
            inertiaVelocity = 0;
            return;
        }
        if (Date.now() - lastDragSampleMs > 90 || Math.abs(inertiaVelocity) < 0.16) {
            inertiaVelocity = 0;
            return;
        }
        inertiaVelocity = Math.max(-4.5, Math.min(4.5, inertiaVelocity));
        inertiaAnchorX = x;
        inertiaAnchorY = y;
        inertiaAnim.lastTickMs = Date.now();
        inertiaAnim.start();
    }

    FrameAnimation {
        id: inertiaAnim
        property real lastTickMs: 0
        onTriggered: {
            const now = Date.now();
            const dt = Math.min(40, Math.max(4, now - lastTickMs));
            lastTickMs = now;
            const step = root.inertiaVelocity * dt;
            if (Math.abs(step) < 0.45 || root.backend.state.viewer) {
                root.stopInertia();
                return;
            }
            root.backend.wheelInput(root.inertiaAnchorX / root.stage.stageScale, root.inertiaAnchorY / root.stage.stageScale, step, 0);
            root.inertiaVelocity *= Math.pow(0.92, dt / 16.0);
        }
    }

    // 非紧凑桌面触摸屏（例如 Windows/Linux 触屏）：保持原单层拖动手势。
    DragHandler {
        target: null
        acceptedDevices: PointerDevice.TouchScreen
        enabled: !root.stage.compactLayout
                 && (root.stage.ios ? (!!root.backend.state.modal || root.backend.state.mode === "detail")
                                    : true)
                 && !root.backend.state.viewer
        xAxis.enabled: false
        property real previousY: 0
        onActiveChanged: previousY = 0
        onTranslationChanged: {
            if (active) {
                const delta = translation.y - previousY;
                previousY = translation.y;
                root.backend.wheelInput(centroid.scenePosition.x / root.stage.stageScale, centroid.scenePosition.y / root.stage.stageScale, delta / root.stage.stageScale, 0);
            }
        }
    }

    // 以下为紧凑竖屏布局（Android 与 iOS 共用）：
    // 触摸拖动：弹窗与歌曲详情整页滚动（含惯性），资料库主界面只有列表区域响应。
    DragHandler {
        target: null
        acceptedDevices: PointerDevice.TouchScreen
        enabled: root.stage.compactLayout
                 && !root.backend.state.viewer
                 && !(root.backend.state.lyricsMode && !root.backend.state.modal)
                 && !(root.backend.state.commentsMode && !root.backend.state.modal)
                 && (!!root.backend.state.modal || root.backend.state.mode === "detail")
        xAxis.enabled: false
        dragThreshold: Math.round(root.dragThreshold)
        property real previousY: 0
        onActiveChanged: {
            if (active) {
                root.stopInertia();
                previousY = 0;
                root.lastDragSampleMs = Date.now();
            } else {
                root.launchInertia(centroid.scenePosition.x, centroid.scenePosition.y);
            }
        }
        onTranslationChanged: {
            if (active) {
                const delta = translation.y - previousY;
                previousY = translation.y;
                root.recordVelocity(delta);
                root.backend.wheelInput(centroid.scenePosition.x / root.stage.stageScale, centroid.scenePosition.y / root.stage.stageScale, delta, 0);
            }
        }
    }

    // 场景和列表各自接收从本区域开始的拖动，跨区后不切换手势所有者。
    Item {
        visible: root.stage.compactLayout && root.backend.state.mode === "archive" && !root.backend.state.modal && !root.backend.state.lyricsMode && !root.backend.state.commentsMode
        width: root.stage.width
        height: (root.backend.state.archiveListY || 0) * root.stage.stageScale

        DragHandler {
            target: null
            acceptedDevices: PointerDevice.TouchScreen
            xAxis.enabled: false
            dragThreshold: Math.round(root.dragThreshold)
            property real previousY: 0
            onActiveChanged: {
                if (active) {
                    root.stopInertia();
                }
                previousY = 0;
            }
            onTranslationChanged: {
                if (active) {
                    const delta = translation.y - previousY;
                    previousY = translation.y;
                    root.backend.wheelInput(centroid.scenePressPosition.x / root.stage.stageScale, centroid.scenePressPosition.y / root.stage.stageScale, delta, 0);
                }
            }
        }
    }

    // 使用一个稳定的输入面覆盖整个列表，条目重绘不会打断按压或误触其他栏目。
    MouseArea {
        visible: root.stage.compactLayout && root.backend.state.mode === "archive" && !root.backend.state.modal && !root.backend.state.lyricsMode && !root.backend.state.commentsMode
        x: 0
        y: (root.backend.state.archiveListY || 0) * root.stage.stageScale
        width: root.stage.width
        height: Math.max(0, ((root.backend.state.playerBounds || {}).y || 0) * root.stage.stageScale - y)
        acceptedButtons: Qt.LeftButton
        preventStealing: true
        property real originY: 0
        property real previousY: 0
        property bool moved: false
        property string pressedAction: ""
        onPressed: function (mouse) {
            root.stopInertia();
            originY = mouse.y;
            previousY = mouse.y;
            moved = false;
            pressedAction = "";
            root.backend.pointer("pointercancel", 0, 0);
            root.backend.action("mobile:archive-begin");
            const px = mouse.x / root.stage.stageScale;
            const py = (y + mouse.y) / root.stage.stageScale;
            // 与 QML 控件的堆叠顺序一致，优先处理后绘制的行内按钮。
            for (let index = root.backend.hits.length - 1; index >= 0; --index) {
                const hit = root.backend.hits[index];
                if (px >= hit.x && px <= hit.x + hit.width && py >= hit.y && py <= hit.y + hit.height) {
                    pressedAction = hit.action;
                    break;
                }
            }
        }
        onPositionChanged: function (mouse) {
            if (!pressed) {
                return;
            }
            if (!moved && Math.abs(mouse.y - originY) <= root.dragThreshold) {
                return;
            }
            moved = true;
            const delta = mouse.y - previousY;
            previousY = mouse.y;
            root.backend.wheelInput(mouse.x / root.stage.stageScale, (y + originY) / root.stage.stageScale, delta, 0);
        }
        onReleased: {
            root.backend.action("mobile:archive-release");
            if (!moved && pressedAction) {
                root.backend.action(pressedAction);
            }
            pressedAction = "";
        }
        onCanceled: {
            root.backend.action("mobile:archive-release");
            pressedAction = "";
        }
        onWheel: function (wheel) {
            root.backend.wheelInput(wheel.x / root.stage.stageScale, (y + wheel.y) / root.stage.stageScale, wheel.pixelDelta.y, wheel.angleDelta.y);
            wheel.accepted = true;
        }
    }

    // 歌词与评论滚动各自占有手势（支持惯性），页头下拉关闭不会误滚动正文。
    Item {
        visible: root.stage.compactLayout && (root.backend.state.lyricsMode || root.backend.state.commentsMode) && !root.backend.state.modal
        y: 158 * root.stage.stageScale * (root.backend.state.compactUnit || 1)
        width: root.width
        height: Math.max(0, ((root.backend.state.playerBounds || {}).y || 0) * root.stage.stageScale - y)
        DragHandler {
            target: null
            acceptedDevices: PointerDevice.TouchScreen
            xAxis.enabled: false
            dragThreshold: Math.round(root.dragThreshold)
            property real previousY: 0
            onActiveChanged: {
                if (active) {
                    root.stopInertia();
                    previousY = 0;
                    root.lastDragSampleMs = Date.now();
                } else {
                    root.launchInertia(centroid.scenePosition.x, centroid.scenePosition.y);
                }
            }
            onTranslationChanged: {
                if (active) {
                    const delta = translation.y - previousY;
                    previousY = translation.y;
                    root.recordVelocity(delta);
                    root.backend.wheelInput(centroid.scenePosition.x / root.stage.stageScale, centroid.scenePosition.y / root.stage.stageScale, delta, 0);
                }
            }
        }
    }
    MouseArea {
        visible: root.stage.compactLayout && (root.backend.state.lyricsMode || root.backend.state.commentsMode) && !root.backend.state.modal
        y: 44 * root.stage.stageScale * (root.backend.state.compactUnit || 1)
        width: root.width
        height: 114 * root.stage.stageScale * (root.backend.state.compactUnit || 1)
        preventStealing: true
        property real originY: 0
        property bool moved: false
        property string tapAction: ""
        onPressed: function (mouse) {
            root.stopInertia();
            originY = mouse.y;
            moved = false;
            tapAction = "";
            const px = mouse.x / root.stage.stageScale;
            const py = (y + mouse.y) / root.stage.stageScale;
            // 与 QML 控件的堆叠顺序一致，优先处理后绘制的行内按钮。
            for (let index = root.backend.hits.length - 1; index >= 0; --index) {
                const hit = root.backend.hits[index];
                if (px >= hit.x && px <= hit.x + hit.width && py >= hit.y && py <= hit.y + hit.height) {
                    tapAction = hit.action;
                    break;
                }
            }
        }
        onPositionChanged: function (mouse) {
            if (!pressed || (!moved && Math.abs(mouse.y - originY) < root.dragThreshold)) {
                return;
            }
            moved = true;
            const prefix = root.backend.state.commentsMode ? "mobile:comments-drag:" : "mobile:lyrics-drag:";
            root.backend.action(prefix + Math.max(0, mouse.y - originY) / root.stage.stageScale);
        }
        onReleased: {
            if (moved) {
                root.backend.action(root.backend.state.commentsMode ? "mobile:comments-release" : "mobile:lyrics-release");
            } else if (tapAction) {
                root.backend.action(tapAction);
            }
        }
        onCanceled: {
            root.backend.action(root.backend.state.commentsMode ? "mobile:comments-drag:0" : "mobile:lyrics-drag:0");
            root.backend.action(root.backend.state.commentsMode ? "mobile:comments-release" : "mobile:lyrics-release");
        }
    }
}
