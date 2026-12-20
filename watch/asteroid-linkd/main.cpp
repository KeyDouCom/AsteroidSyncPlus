#include <QCoreApplication>
#include <QDBusAbstractAdaptor>
#include <QDBusConnection>
#include <QDBusInterface>
#include <QDBusMessage>
#include <QDBusMetaType>
#include <QDBusObjectPath>
#include <QDBusPendingCall>
#include <QDBusPendingCallWatcher>
#include <QDBusReply>
#include <QDBusServiceWatcher>
#include <QDBusVariant>
#include <QFile>
#include <QHash>
#include <QJsonDocument>
#include <QJsonObject>
#include <QPointer>
#include <QTcpServer>
#include <QTcpSocket>
#include <QTimer>
#include <QUrl>
#include <QUrlQuery>
#include <QtEndian>
#include <QDebug>

using InterfaceMap = QMap<QString, QVariantMap>;
using ManagedObjectsMap = QMap<QDBusObjectPath, InterfaceMap>;

Q_DECLARE_METATYPE(InterfaceMap)
Q_DECLARE_METATYPE(ManagedObjectsMap)

static const QString APP_PATH = QStringLiteral("/org/asteroidos/link");
static const QString SVC_PATH = QStringLiteral("/org/asteroidos/link/service0");
static const QString TX_PATH  = QStringLiteral("/org/asteroidos/link/service0/char0");
static const QString RX_PATH  = QStringLiteral("/org/asteroidos/link/service0/char1");

static const QString SVC_UUID = QStringLiteral("0000a071-0000-0000-0000-00a57e401d05");
static const QString TX_UUID  = QStringLiteral("0000a001-0000-0000-0000-00a57e401d05");
static const QString RX_UUID  = QStringLiteral("0000a002-0000-0000-0000-00a57e401d05");

class LinkBridgeDaemon;

// --- ObjectManager on /org/asteroidos/link ---
class ObjectManagerAdaptor : public QDBusAbstractAdaptor {
    Q_OBJECT
    Q_CLASSINFO("D-Bus Interface", "org.freedesktop.DBus.ObjectManager")
public:
    explicit ObjectManagerAdaptor(QObject *parent) : QDBusAbstractAdaptor(parent) {}

public slots:
    ManagedObjectsMap GetManagedObjects() {
        ManagedObjectsMap objs;

        InterfaceMap svcIfaces;
        QVariantMap svcProps;
        svcProps.insert(QStringLiteral("UUID"), SVC_UUID);
        svcProps.insert(QStringLiteral("Primary"), true);
        svcProps.insert(QStringLiteral("Characteristics"),
                        QVariant::fromValue(QList<QDBusObjectPath>{QDBusObjectPath(TX_PATH), QDBusObjectPath(RX_PATH)}));
        svcIfaces.insert(QStringLiteral("org.bluez.GattService1"), svcProps);
        objs.insert(QDBusObjectPath(SVC_PATH), svcIfaces);

        InterfaceMap txIfaces;
        QVariantMap txProps;
        txProps.insert(QStringLiteral("UUID"), TX_UUID);
        txProps.insert(QStringLiteral("Service"), QVariant::fromValue(QDBusObjectPath(SVC_PATH)));
        txProps.insert(QStringLiteral("Flags"), QStringList{QStringLiteral("write"), QStringLiteral("write-without-response")});
        txIfaces.insert(QStringLiteral("org.bluez.GattCharacteristic1"), txProps);
        objs.insert(QDBusObjectPath(TX_PATH), txIfaces);

        InterfaceMap rxIfaces;
        QVariantMap rxProps;
        rxProps.insert(QStringLiteral("UUID"), RX_UUID);
        rxProps.insert(QStringLiteral("Service"), QVariant::fromValue(QDBusObjectPath(SVC_PATH)));
        rxProps.insert(QStringLiteral("Flags"), QStringList{QStringLiteral("notify"), QStringLiteral("read")});
        rxIfaces.insert(QStringLiteral("org.bluez.GattCharacteristic1"), rxProps);
        objs.insert(QDBusObjectPath(RX_PATH), rxIfaces);

        return objs;
    }
};

// --- TX Characteristic (Phone -> Watch) ---
class TxCharAdaptor : public QDBusAbstractAdaptor {
    Q_OBJECT
    Q_CLASSINFO("D-Bus Interface", "org.bluez.GattCharacteristic1")
    Q_PROPERTY(QString UUID READ uuid)
    Q_PROPERTY(QDBusObjectPath Service READ service)
    Q_PROPERTY(QStringList Flags READ flags)
public:
    explicit TxCharAdaptor(QObject *parent) : QDBusAbstractAdaptor(parent) {}
    QString uuid() const { return TX_UUID; }
    QDBusObjectPath service() const { return QDBusObjectPath(SVC_PATH); }
    QStringList flags() const { return {QStringLiteral("write"), QStringLiteral("write-without-response")}; }

signals:
    void chunkReceived(const QByteArray &data);

public slots:
    void WriteValue(const QByteArray &value, const QVariantMap &) {
        emit chunkReceived(value);
    }
};

// --- RX Characteristic (Watch -> Phone Notify) ---
class RxCharAdaptor : public QDBusAbstractAdaptor {
    Q_OBJECT
    Q_CLASSINFO("D-Bus Interface", "org.bluez.GattCharacteristic1")
    Q_PROPERTY(QString UUID READ uuid)
    Q_PROPERTY(QDBusObjectPath Service READ service)
    Q_PROPERTY(QStringList Flags READ flags)
    Q_PROPERTY(bool Notifying READ notifying)
    Q_PROPERTY(QByteArray Value READ value)
public:
    explicit RxCharAdaptor(QObject *parent) : QDBusAbstractAdaptor(parent) {}
    QString uuid() const { return RX_UUID; }
    QDBusObjectPath service() const { return QDBusObjectPath(SVC_PATH); }
    QStringList flags() const { return {QStringLiteral("notify"), QStringLiteral("read")}; }
    bool notifying() const { return m_notifying; }
    bool everSubscribed() const { return m_everSubscribed; }
    QByteArray value() const { return m_lastValue; }

    void sendChunk(const QByteArray &chunk) {
        m_lastValue = chunk;
        if (!m_notifying) return;
        QDBusMessage sig = QDBusMessage::createSignal(
            RX_PATH,
            QStringLiteral("org.freedesktop.DBus.Properties"),
            QStringLiteral("PropertiesChanged"));
        QVariantMap changed;
        changed.insert(QStringLiteral("Value"), chunk);
        sig << QStringLiteral("org.bluez.GattCharacteristic1") << changed << QStringList();
        QDBusConnection::systemBus().send(sig);
    }

signals:
    void subscribed();

public slots:
    QByteArray ReadValue(const QVariantMap &) { return m_lastValue; }
    void StartNotify() {
        m_everSubscribed = true;
        if (!m_notifying) {
            m_notifying = true;
            qInfo() << "[asteroid-linkd] Phone subscribed to BLE Bridge RX";
            emit subscribed();
        }
    }
    void StopNotify() {
        m_notifying = false;
        qInfo() << "[asteroid-linkd] Phone unsubscribed from BLE Bridge RX";
    }

private:
    bool m_notifying = false;
    bool m_everSubscribed = false;
    QByteArray m_lastValue;
};

// --- Main Bridge Daemon ---
class LinkBridgeDaemon : public QObject {
    Q_OBJECT
public:
    LinkBridgeDaemon() {
        qDBusRegisterMetaType<InterfaceMap>();
        qDBusRegisterMetaType<ManagedObjectsMap>();

        auto bus = QDBusConnection::systemBus();
        m_appObj = new QObject(this);
        new ObjectManagerAdaptor(m_appObj);
        bus.registerObject(APP_PATH, m_appObj);

        m_txObj = new QObject(this);
        m_txAdaptor = new TxCharAdaptor(m_txObj);
        connect(m_txAdaptor, &TxCharAdaptor::chunkReceived, this, &LinkBridgeDaemon::onTxChunk);
        bus.registerObject(TX_PATH, m_txObj);

        m_rxObj = new QObject(this);
        m_rxAdaptor = new RxCharAdaptor(m_rxObj);
        bus.registerObject(RX_PATH, m_rxObj);

        registerWithBlueZ();
        trustPairedDevices();
        startLocalHttpServer();

        // Push live watch battery/board temperature to phone every 60s when connected
        auto *tempTimer = new QTimer(this);
        connect(tempTimer, &QTimer::timeout, this, &LinkBridgeDaemon::pushWatchTemp);
        tempTimer->start(60000);
        connect(m_rxAdaptor, &RxCharAdaptor::subscribed, this, [this]() {
            QTimer::singleShot(1200, this, &LinkBridgeDaemon::pushWatchTemp);
        });

        // Auto re-register GATT service if bluetoothd restarts or recovers
        auto *bluezWatcher = new QDBusServiceWatcher(
            QStringLiteral("org.bluez"),
            QDBusConnection::systemBus(),
            QDBusServiceWatcher::WatchForRegistration | QDBusServiceWatcher::WatchForUnregistration,
            this);
        connect(bluezWatcher, &QDBusServiceWatcher::serviceUnregistered, this, [this]() {
            qInfo() << "[asteroid-linkd] BlueZ unregistered — clearing notify state";
            m_rxAdaptor->StopNotify();
        });
        connect(bluezWatcher, &QDBusServiceWatcher::serviceRegistered, this, [this]() {
            qInfo() << "[asteroid-linkd] BlueZ appeared — re-registering GATT service (0000a071)";
            QTimer::singleShot(1500, this, [this]() {
                registerWithBlueZ();
                trustPairedDevices();
            });
        });

        // Watch BlueZ Device1 Connected changes so abrupt BLE disconnects immediately clear notifying state
        QDBusConnection::systemBus().connect(
            QStringLiteral("org.bluez"),
            QString(),
            QStringLiteral("org.freedesktop.DBus.Properties"),
            QStringLiteral("PropertiesChanged"),
            this,
            SLOT(onBluezPropertiesChanged(QString, QVariantMap, QStringList)));
    }

private slots:
    void onBluezPropertiesChanged(const QString &iface, const QVariantMap &changed, const QStringList &) {
        if (iface == QStringLiteral("org.bluez.Device1") &&
            changed.contains(QStringLiteral("Connected"))) {
            const bool nowConnected = changed.value(QStringLiteral("Connected")).toBool();
            if (!nowConnected) {
                if (!hasConnectedBtDevice()) {
                    qInfo() << "[asteroid-linkd] BLE device disconnected — clearing notify state";
                    m_rxAdaptor->StopNotify();
                    failAllPendingHttp(503, "{\"error\":\"Phone disconnected\"}");
                }
            } else if (m_rxAdaptor->everSubscribed() && !m_rxAdaptor->notifying()) {
                // BlueZ persists CCCD subscriptions for bonded devices and does not always re-fire StartNotify on reconnect
                qInfo() << "[asteroid-linkd] Bonded BLE device reconnected — restoring notify state";
                m_rxAdaptor->StartNotify();
            }
        }
    }

private:
    bool hasConnectedBtDevice() {
        QDBusInterface om(
            QStringLiteral("org.bluez"),
            QStringLiteral("/"),
            QStringLiteral("org.freedesktop.DBus.ObjectManager"),
            QDBusConnection::systemBus());
        QDBusReply<ManagedObjectsMap> reply = om.call(QStringLiteral("GetManagedObjects"));
        if (!reply.isValid()) return false;
        const ManagedObjectsMap objs = reply.value();
        for (auto it = objs.constBegin(); it != objs.constEnd(); ++it) {
            if (!it.value().contains(QStringLiteral("org.bluez.Device1"))) continue;
            if (it.value().value(QStringLiteral("org.bluez.Device1")).value(QStringLiteral("Connected")).toBool()) {
                return true;
            }
        }
        return false;
    }

    bool isPhoneReallyConnected() {
        if (!m_rxAdaptor->notifying()) return false;
        if (!hasConnectedBtDevice()) {
            m_rxAdaptor->StopNotify();
            return false;
        }
        return true;
    }

    void failAllPendingHttp(int code, const QByteArray &body) {
        const auto ids = m_pendingHttp.keys();
        for (int id : ids) {
            QPointer<QTcpSocket> sock = m_pendingHttp.take(id);
            if (sock) writeHttpResponse(sock, code, QStringLiteral("application/json"), body);
        }
    }
    void registerWithBlueZ() {
        auto *gattMgr = new QDBusInterface(
            QStringLiteral("org.bluez"),
            QStringLiteral("/org/bluez/hci0"),
            QStringLiteral("org.bluez.GattManager1"),
            QDBusConnection::systemBus(),
            this);
        QDBusPendingCall pending = gattMgr->asyncCall(
            QStringLiteral("RegisterApplication"),
            QVariant::fromValue(QDBusObjectPath(APP_PATH)),
            QVariantMap());
        auto *watcher = new QDBusPendingCallWatcher(pending, this);
        connect(watcher, &QDBusPendingCallWatcher::finished, this, [this, watcher, gattMgr]() {
            QDBusPendingReply<> reply = *watcher;
            if (reply.isError()) {
                qWarning() << "[asteroid-linkd] RegisterApplication failed:" << reply.error().message();
                QTimer::singleShot(5000, this, &LinkBridgeDaemon::registerWithBlueZ);
            } else {
                qInfo() << "[asteroid-linkd] Registered BLE Bridge GATT service (0000a071) with BlueZ";
            }
            watcher->deleteLater();
            gattMgr->deleteLater();
        });
    }

    void trustPairedDevices() {
        QDBusInterface om(
            QStringLiteral("org.bluez"),
            QStringLiteral("/"),
            QStringLiteral("org.freedesktop.DBus.ObjectManager"),
            QDBusConnection::systemBus());
        QDBusReply<ManagedObjectsMap> reply = om.call(QStringLiteral("GetManagedObjects"));
        if (!reply.isValid()) return;
        const ManagedObjectsMap objs = reply.value();
        for (auto it = objs.constBegin(); it != objs.constEnd(); ++it) {
            if (!it.value().contains(QStringLiteral("org.bluez.Device1"))) continue;
            const QVariantMap devProps = it.value().value(QStringLiteral("org.bluez.Device1"));
            if (devProps.value(QStringLiteral("Paired")).toBool() && !devProps.value(QStringLiteral("Trusted")).toBool()) {
                QDBusInterface propIface(
                    QStringLiteral("org.bluez"),
                    it.key().path(),
                    QStringLiteral("org.freedesktop.DBus.Properties"),
                    QDBusConnection::systemBus());
                propIface.call(QStringLiteral("Set"),
                               QStringLiteral("org.bluez.Device1"),
                               QStringLiteral("Trusted"),
                               QVariant::fromValue(QDBusVariant(true)));
                qInfo() << "[asteroid-linkd] Marked paired device Trusted:" << it.key().path();
            }
        }
    }

    void setBluetoothAlias(const QString &alias) {
        if (alias.trimmed().isEmpty()) return;
        QDBusInterface propIface(
            QStringLiteral("org.bluez"),
            QStringLiteral("/org/bluez/hci0"),
            QStringLiteral("org.freedesktop.DBus.Properties"),
            QDBusConnection::systemBus());
        propIface.call(QStringLiteral("Set"),
                       QStringLiteral("org.bluez.Adapter1"),
                       QStringLiteral("Alias"),
                       QVariant::fromValue(QDBusVariant(alias.trimmed())));
        qInfo() << "[asteroid-linkd] Updated Bluetooth Alias to:" << alias.trimmed();
    }

    void sendJsonToPhone(const QJsonObject &obj) {
        QByteArray payload = QJsonDocument(obj).toJson(QJsonDocument::Compact);
        QByteArray framed(4 + payload.size(), '\0');
        qToLittleEndian<qint32>(payload.size(), reinterpret_cast<uchar *>(framed.data()));
        memcpy(framed.data() + 4, payload.constData(), payload.size());

        const int chunkSize = 480;
        for (int offset = 0; offset < framed.size(); offset += chunkSize) {
            m_rxAdaptor->sendChunk(framed.mid(offset, chunkSize));
        }
    }

    void onTxChunk(const QByteArray &chunk) {
        // Receiving any packet on our custom 0000a071 bridge characteristic proves AsteroidSync+ is live
        if (!m_rxAdaptor->notifying()) {
            qInfo() << "[asteroid-linkd] Received bridge TX packet — restoring notify state";
            m_rxAdaptor->StartNotify();
        }
        m_rxBuf.append(chunk);
        while (true) {
            if (m_expectedLen < 0) {
                if (m_rxBuf.size() < 4) return;
                m_expectedLen = qFromLittleEndian<qint32>(reinterpret_cast<const uchar *>(m_rxBuf.constData()));
                m_rxBuf.remove(0, 4);
                if (m_expectedLen <= 0 || m_expectedLen > 262144) {
                    m_expectedLen = -1;
                    m_rxBuf.clear();
                    return;
                }
            }
            if (m_rxBuf.size() < m_expectedLen) return;
            QByteArray payload = m_rxBuf.left(m_expectedLen);
            m_rxBuf.remove(0, m_expectedLen);
            m_expectedLen = -1;
            handlePhoneJson(QJsonDocument::fromJson(payload).object());
        }
    }

    void pushWatchTemp() {
        if (!m_rxAdaptor->notifying()) return;
        QFile f(QStringLiteral("/sys/class/power_supply/battery/temp"));
        if (!f.open(QIODevice::ReadOnly)) return;
        bool ok = false;
        const int tenths = QString::fromLatin1(f.readAll()).trimmed().toInt(&ok);
        if (!ok) return;
        QJsonObject obj;
        obj.insert(QStringLiteral("type"), QStringLiteral("watch_temp"));
        obj.insert(QStringLiteral("temp_c"), tenths / 10.0);
        sendJsonToPhone(obj);
    }

    void handlePhoneJson(const QJsonObject &obj) {
        const QString type = obj.value(QStringLiteral("type")).toString();
        if (type == QStringLiteral("sync_req")) {
            pushWatchTemp();
        } else if (type == QStringLiteral("phone_battery")) {
            m_phoneBattery = obj.value(QStringLiteral("level")).toInt(-1);
            m_phoneCharging = obj.value(QStringLiteral("charging")).toBool(false);
            QFile f(QStringLiteral("/tmp/asteroid-link-phone.json"));
            if (f.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
                f.write(QJsonDocument(obj).toJson(QJsonDocument::Compact));
            }
        } else if (type == QStringLiteral("rename")) {
            setBluetoothAlias(obj.value(QStringLiteral("name")).toString());
        } else if (type == QStringLiteral("http_res")) {
            const int id = obj.value(QStringLiteral("id")).toInt();
            QPointer<QTcpSocket> sock = m_pendingHttp.take(id);
            if (!sock) return;
            const int status = obj.value(QStringLiteral("status")).toInt(502);
            const QString contentType = obj.value(QStringLiteral("content_type")).toString(QStringLiteral("application/json"));
            const QString encoding = obj.value(QStringLiteral("encoding")).toString(QStringLiteral("raw"));
            QByteArray body = QByteArray::fromBase64(obj.value(QStringLiteral("body_b64")).toString().toLatin1());
            if (encoding == QStringLiteral("qzip")) {
                body = qUncompress(body);
            }
            writeHttpResponse(sock, status > 0 ? status : 502, contentType, body);
        } else if (type == QStringLiteral("input_res")) {
            const int id = obj.value(QStringLiteral("id")).toInt();
            QPointer<QTcpSocket> sock = m_pendingInput.take(id);
            if (!sock) return;
            QJsonObject out;
            out.insert(QStringLiteral("status"), obj.value(QStringLiteral("status")).toString(QStringLiteral("cancelled")));
            out.insert(QStringLiteral("value"), obj.value(QStringLiteral("value")).toString());
            writeHttpResponse(sock, 200, QStringLiteral("application/json"),
                              QJsonDocument(out).toJson(QJsonDocument::Compact));
        }
    }

    void startLocalHttpServer() {
        m_server = new QTcpServer(this);
        connect(m_server, &QTcpServer::newConnection, this, [this]() {
            while (auto *sock = m_server->nextPendingConnection()) {
                connect(sock, &QTcpSocket::readyRead, this, [this, sock]() {
                    handleHttpClient(sock);
                });
            }
        });
        if (m_server->listen(QHostAddress::LocalHost, 8765)) {
            qInfo() << "[asteroid-linkd] Local BLE HTTP Proxy listening on 127.0.0.1:8765";
        } else {
            qWarning() << "[asteroid-linkd] Failed to bind 127.0.0.1:8765:" << m_server->errorString();
        }
    }

    void handleHttpClient(QTcpSocket *sock) {
        QByteArray req = sock->property("rxBuf").toByteArray() + sock->readAll();
        sock->setProperty("rxBuf", req);

        const int headerEnd = req.indexOf("\r\n\r\n");
        if (headerEnd < 0) return; // Wait for full HTTP headers

        // Check Content-Length for POST requests so we don't parse before the JSON body arrives
        int contentLen = 0;
        const QList<QByteArray> hdrLines = req.left(headerEnd).split('\n');
        for (const QByteArray &hl : hdrLines) {
            if (hl.toLower().startsWith("content-length:")) {
                contentLen = hl.mid(15).trimmed().toInt();
                break;
            }
        }
        if (req.size() < headerEnd + 4 + contentLen) return; // Wait for full POST body

        const int lineEnd = req.indexOf("\r\n");
        if (lineEnd < 0) return;
        const QList<QByteArray> parts = req.left(lineEnd).split(' ');
        if (parts.size() < 2) return;

        const QUrl url(QString::fromUtf8(parts[1]));
        const QString path = url.path();

        if (path == QStringLiteral("/status")) {
            QJsonObject st;
            st.insert(QStringLiteral("connected"), isPhoneReallyConnected());
            st.insert(QStringLiteral("phone_battery"), m_phoneBattery);
            st.insert(QStringLiteral("charging"), m_phoneCharging);
            writeHttpResponse(sock, 200, QStringLiteral("application/json"),
                              QJsonDocument(st).toJson(QJsonDocument::Compact));
        } else if (path == QStringLiteral("/find-phone")) {
            QJsonObject msg;
            msg.insert(QStringLiteral("type"), QStringLiteral("find_phone"));
            sendJsonToPhone(msg);
            writeHttpResponse(sock, 200, QStringLiteral("application/json"), "{\"ok\":true}");
        } else if (path == QStringLiteral("/toggle-dnd")) {
            QJsonObject msg;
            msg.insert(QStringLiteral("type"), QStringLiteral("toggle_dnd"));
            sendJsonToPhone(msg);
            writeHttpResponse(sock, 200, QStringLiteral("application/json"), "{\"ok\":true}");
        } else if (path == QStringLiteral("/proxy")) {
            const QString target = QUrlQuery(url).queryItemValue(QStringLiteral("url"), QUrl::FullyDecoded);
            if (!isPhoneReallyConnected()) {
                writeHttpResponse(sock, 503, QStringLiteral("application/json"), "{\"error\":\"Phone not connected\"}");
                return;
            }
            if (target.isEmpty()) {
                writeHttpResponse(sock, 400, QStringLiteral("application/json"), "{\"error\":\"Missing url\"}");
                return;
            }
            const int id = ++m_nextReqId;
            m_pendingHttp.insert(id, sock);
            QJsonObject msg;
            msg.insert(QStringLiteral("type"), QStringLiteral("http_req"));
            msg.insert(QStringLiteral("id"), id);
            msg.insert(QStringLiteral("url"), target);
            sendJsonToPhone(msg);

            QTimer::singleShot(25000, this, [this, id]() {
                QPointer<QTcpSocket> s = m_pendingHttp.take(id);
                if (s) writeHttpResponse(s, 504, QStringLiteral("application/json"), "{\"error\":\"BLE proxy timeout\"}");
            });
        } else if (path == QStringLiteral("/input")) {
            if (!isPhoneReallyConnected()) {
                writeHttpResponse(sock, 503, QStringLiteral("application/json"), "{\"error\":\"Phone not connected\"}");
                return;
            }
            const int bodySep = req.indexOf("\r\n\r\n");
            QByteArray bodyBytes = (bodySep >= 0) ? req.mid(bodySep + 4) : QByteArray();
            QJsonObject reqObj = QJsonDocument::fromJson(bodyBytes).object();
            const int id = ++m_nextReqId;
            m_pendingInput.insert(id, sock);

            // If the watch app aborts/cancels its request, notify the phone to dismiss the sheet & notification
            connect(sock, &QTcpSocket::disconnected, this, [this, id]() {
                if (m_pendingInput.remove(id) > 0) {
                    QJsonObject cancelMsg;
                    cancelMsg.insert(QStringLiteral("type"), QStringLiteral("input_cancel"));
                    cancelMsg.insert(QStringLiteral("id"), id);
                    sendJsonToPhone(cancelMsg);
                }
            });

            QJsonObject msg;
            msg.insert(QStringLiteral("type"), QStringLiteral("input_req"));
            msg.insert(QStringLiteral("id"), id);
            msg.insert(QStringLiteral("app"), reqObj.value(QStringLiteral("app")).toString(QStringLiteral("Watch App")));
            msg.insert(QStringLiteral("title"), reqObj.value(QStringLiteral("title")).toString(QStringLiteral("Enter Text")));
            msg.insert(QStringLiteral("hint"), reqObj.value(QStringLiteral("hint")).toString());
            msg.insert(QStringLiteral("hint_url"), reqObj.value(QStringLiteral("hint_url")).toString());
            msg.insert(QStringLiteral("hint_link_label"), reqObj.value(QStringLiteral("hint_link_label")).toString());
            msg.insert(QStringLiteral("secret"), reqObj.value(QStringLiteral("secret")).toBool(false));
            sendJsonToPhone(msg);

            // Generous 5-minute timeout so user can switch to browser/password manager and back
            QTimer::singleShot(300000, this, [this, id]() {
                QPointer<QTcpSocket> s = m_pendingInput.take(id);
                if (s) writeHttpResponse(s, 504, QStringLiteral("application/json"), "{\"status\":\"timeout\"}");
            });
        } else {
            writeHttpResponse(sock, 404, QStringLiteral("text/plain"), "Not found");
        }
    }

    void writeHttpResponse(QTcpSocket *sock, int status, const QString &contentType, const QByteArray &body) {
        QByteArray hdr = "HTTP/1.1 " + QByteArray::number(status) + " OK\r\n"
                         "Content-Type: " + contentType.toUtf8() + "\r\n"
                         "Content-Length: " + QByteArray::number(body.size()) + "\r\n"
                         "Connection: close\r\n\r\n";
        sock->write(hdr);
        sock->write(body);
        sock->flush();
        connect(sock, &QTcpSocket::disconnected, sock, &QObject::deleteLater);
        sock->disconnectFromHost();
    }

    QObject *m_appObj = nullptr;
    QObject *m_txObj = nullptr;
    QObject *m_rxObj = nullptr;
    TxCharAdaptor *m_txAdaptor = nullptr;
    RxCharAdaptor *m_rxAdaptor = nullptr;
    QTcpServer *m_server = nullptr;

    QByteArray m_rxBuf;
    qint32 m_expectedLen = -1;
    int m_nextReqId = 0;
    int m_phoneBattery = -1;
    bool m_phoneCharging = false;
    QHash<int, QPointer<QTcpSocket>> m_pendingHttp;
    QHash<int, QPointer<QTcpSocket>> m_pendingInput;
};

int main(int argc, char *argv[]) {
    QCoreApplication app(argc, argv);
    LinkBridgeDaemon daemon;
    return app.exec();
}

#include "main.moc"
