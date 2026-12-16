import QtQuick 2.9
import org.asteroid.controls 1.0

Application {
    id: app
    centerColor: "#2D1810"
    outerColor: "#09080A"

    property bool bridgeConnected: false
    property int phoneBattery: -1
    property bool phoneCharging: false
    property string footerText: "Checking BLE Bridge..."
    property bool ringingNow: false

    function pollStatus() {
        var xhr = new XMLHttpRequest()
        xhr.onreadystatechange = function() {
            if (xhr.readyState === XMLHttpRequest.DONE) {
                if (xhr.status === 200) {
                    try {
                        var st = JSON.parse(xhr.responseText)
                        app.bridgeConnected = !!st.connected
                        app.phoneBattery = (st.phone_battery !== undefined) ? st.phone_battery : -1
                        app.phoneCharging = !!st.charging
                        if (!app.ringingNow) {
                            app.footerText = app.bridgeConnected ? "BLE Bridge Active" : "Waiting for AsteroidSync+"
                        }
                    } catch (e) {
                        app.bridgeConnected = false
                    }
                } else {
                    app.bridgeConnected = false
                    app.footerText = "asteroid-linkd not running"
                }
            }
        }
        xhr.open("GET", "http://127.0.0.1:8765/status")
        xhr.send()
    }

    function sendBridgePost(path, feedbackMsg) {
        var xhr = new XMLHttpRequest()
        xhr.onreadystatechange = function() {
            if (xhr.readyState === XMLHttpRequest.DONE) {
                if (xhr.status === 200) {
                    app.footerText = feedbackMsg
                    resetFooterTimer.restart()
                } else {
                    app.footerText = "Phone not connected"
                    resetFooterTimer.restart()
                }
            }
        }
        xhr.open("POST", "http://127.0.0.1:8765" + path)
        xhr.send()
    }

    Component.onCompleted: pollStatus()

    Timer {
        interval: 4000
        running: true
        repeat: true
        onTriggered: app.pollStatus()
    }

    Timer {
        id: resetFooterTimer
        interval: 15000
        onTriggered: {
            app.ringingNow = false
            app.footerText = app.bridgeConnected ? "BLE Bridge Active" : "Waiting for AsteroidSync+"
        }
    }

    // Subtle Solar Ember orbital arc backdrop matching AsteroidSync+
    Canvas {
        anchors.fill: parent
        onPaint: {
            var ctx = getContext("2d")
            ctx.clearRect(0, 0, width, height)
            var grad = ctx.createRadialGradient(width * 0.5, height * 0.25, 10, width * 0.5, height * 0.35, width * 0.65)
            grad.addColorStop(0, "rgba(234, 88, 12, 0.28)")
            grad.addColorStop(0.55, "rgba(154, 52, 18, 0.12)")
            grad.addColorStop(1, "rgba(9, 8, 10, 0)")
            ctx.fillStyle = grad
            ctx.fillRect(0, 0, width, height)

            ctx.strokeStyle = "rgba(251, 146, 60, 0.32)"
            ctx.lineWidth = 1.6
            ctx.beginPath()
            ctx.arc(width * 0.5, height * 0.65, width * 0.58, Math.PI * 1.15, Math.PI * 1.85)
            ctx.stroke()
        }
    }

    Column {
        anchors.centerIn: parent
        width: parent.width * 0.78
        spacing: Dims.h(2.8)

        // Header: PHONE LINK + Status / Battery + Companion subtitle
        Column {
            anchors.horizontalCenter: parent.horizontalCenter
            spacing: Dims.h(0.8)

            Text {
                anchors.horizontalCenter: parent.horizontalCenter
                text: "PHONE LINK"
                color: "#FB923C"
                font.pixelSize: Dims.h(3.2)
                font.bold: true
                font.letterSpacing: 1.6
            }

            Row {
                anchors.horizontalCenter: parent.horizontalCenter
                spacing: Dims.w(2.0)

                Rectangle {
                    width: Dims.h(2.2)
                    height: width
                    radius: width / 2
                    anchors.verticalCenter: parent.verticalCenter
                    color: app.bridgeConnected ? "#34D399" : "#FBBF24"
                }

                Text {
                    anchors.verticalCenter: parent.verticalCenter
                    text: {
                        if (!app.bridgeConnected) return "Disconnected"
                        if (app.phoneBattery >= 0) {
                            return "Connected • " + app.phoneBattery + "%" + (app.phoneCharging ? " ⚡" : "")
                        }
                        return "Connected"
                    }
                    color: app.bridgeConnected ? "#FFFFFF" : "#FBBF24"
                    font.pixelSize: Dims.h(3.8)
                    font.bold: true
                }
            }

            Text {
                anchors.horizontalCenter: parent.horizontalCenter
                text: "Companion for AsteroidSync+"
                color: "#88FFFFFF"
                font.pixelSize: Dims.h(2.8)
            }
        }

        // Main Smoky-Glass Wrist Actions (Connected)
        Column {
            visible: app.bridgeConnected
            width: parent.width
            spacing: Dims.h(2.6)

            // 1. Ring My Phone (tap again to stop)
            Rectangle {
                width: parent.width
                height: Dims.h(16.5)
                radius: height / 2
                color: ringArea.pressed ? "#E02B1D18" : "#C81C1719"
                border.width: 1
                border.color: app.ringingNow ? "#AAFB923C" : "#2EFFD7B4"

                Rectangle {
                    anchors.left: parent.left
                    anchors.leftMargin: Dims.w(3.5)
                    anchors.verticalCenter: parent.verticalCenter
                    width: Dims.h(10.0)
                    height: width
                    radius: width / 2
                    color: app.ringingNow ? "#44EF4444" : "#29EA580C"
                    Icon {
                        anchors.centerIn: parent
                        width: Dims.h(5.2)
                        height: width
                        name: "ios-notifications"
                        color: app.ringingNow ? "#F87171" : "#FB923C"
                    }
                }

                Column {
                    anchors.centerIn: parent
                    spacing: 1
                    Text {
                        anchors.horizontalCenter: parent.horizontalCenter
                        text: app.ringingNow ? "Stop Ringing" : "Ring My Phone"
                        color: "#FFFFFF"
                        font.pixelSize: Dims.h(4.2)
                        font.bold: true
                    }
                    Text {
                        anchors.horizontalCenter: parent.horizontalCenter
                        text: app.ringingNow ? "Tap to silence phone" : "Rings even on silent"
                        color: "#99FFFFFF"
                        font.pixelSize: Dims.h(2.7)
                    }
                }

                MouseArea {
                    id: ringArea
                    anchors.fill: parent
                    onClicked: {
                        app.ringingNow = !app.ringingNow
                        app.sendBridgePost("/find-phone", app.ringingNow ? "Ringing phone..." : "Stopped ringing")
                    }
                }
            }

            // 2. Toggle Phone DND
            Rectangle {
                width: parent.width
                height: Dims.h(16.5)
                radius: height / 2
                color: dndArea.pressed ? "#E02B1D18" : "#C81C1719"
                border.width: 1
                border.color: "#2EFFD7B4"

                Rectangle {
                    anchors.left: parent.left
                    anchors.leftMargin: Dims.w(3.5)
                    anchors.verticalCenter: parent.verticalCenter
                    width: Dims.h(10.0)
                    height: width
                    radius: width / 2
                    color: "#29EA580C"
                    Icon {
                        anchors.centerIn: parent
                        width: Dims.h(5.2)
                        height: width
                        name: "ios-moon"
                        color: "#FB923C"
                    }
                }

                Column {
                    anchors.centerIn: parent
                    spacing: 1
                    Text {
                        anchors.horizontalCenter: parent.horizontalCenter
                        text: "Toggle Phone DND"
                        color: "#FFFFFF"
                        font.pixelSize: Dims.h(4.2)
                        font.bold: true
                    }
                    Text {
                        anchors.horizontalCenter: parent.horizontalCenter
                        text: "Mute / unmute phone"
                        color: "#99FFFFFF"
                        font.pixelSize: Dims.h(2.7)
                    }
                }

                MouseArea {
                    id: dndArea
                    anchors.fill: parent
                    onClicked: app.sendBridgePost("/toggle-dnd", "Toggled DND on phone")
                }
            }
        }

        // Offline Fallback Card
        Rectangle {
            visible: !app.bridgeConnected
            width: parent.width
            height: Dims.h(26)
            radius: Dims.h(4.5)
            color: "#C81C1719"
            border.width: 1
            border.color: "#26FFD7B4"

            Column {
                anchors.centerIn: parent
                width: parent.width * 0.86
                spacing: Dims.h(1.5)
                Text {
                    anchors.horizontalCenter: parent.horizontalCenter
                    text: "Phone Bridge Offline"
                    color: "#FDBA74"
                    font.pixelSize: Dims.h(4.0)
                    font.bold: true
                }
                Text {
                    width: parent.width
                    horizontalAlignment: Text.AlignHCenter
                    wrapMode: Text.WordWrap
                    text: "Open AsteroidSync+ on your phone to connect over Bluetooth."
                    color: "#99FFFFFF"
                    font.pixelSize: Dims.h(3.0)
                }
            }
        }

        // Footer micro status
        Text {
            anchors.horizontalCenter: parent.horizontalCenter
            text: app.footerText
            color: "#80FDBA74"
            font.pixelSize: Dims.h(2.8)
            MouseArea {
                anchors.fill: parent
                onClicked: app.pollStatus()
            }
        }
    }
}
