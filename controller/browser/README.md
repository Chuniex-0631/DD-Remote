<!-- SPDX-License-Identifier: Apache-2.0 -->
# DD远程网页控制端

普通浏览器可以操作已允许的 Android 应用，接收虚拟屏幕画面和支持的音频，并使用触控、鼠标、键盘和文字输入。网关运行在你信任、能连接到被控手机的电脑上。网页和设备连接都由这台电脑提供。手机端可沿用支持该协议的 DD远程 Host。

## 在电脑上使用

1. 安装 Node.js 22 或更高版本，下载本分支源码并解压，或克隆本分支。在包含 `controller` 目录的仓库根目录打开终端。运行时只使用 Node.js 标准库。
2. 在 Android 手机开启远程控制，在「添加设备 → 局域网连接」启用局域网并切到「配对码」。从手机的 Wi-Fi 详情查看 IPv4 地址。
3. 将以下示例 IP 替换成手机的地址。要控制多台手机，可以重复添加 `--phone`。

```sh
node controller/browser/server.mjs --phone 192.168.1.23
```

4. 在这台电脑的浏览器打开终端显示的完整启动链接。选中手机，点击「读取安全校验码」，将三组字符与手机上的安全校验码逐组核对。一致后继续，输入手机当前的六位配对码，再输入访问密码。
5. 在控制页面的设置中可返回设备列表或忘记配对。手机机主可以在 DD远程 中断开会话或撤销已配对设备。关闭网关进程可使用 Ctrl+C。

## 从另一部手机或平板打开

默认地址 `127.0.0.1:47830` 仅供网关所在电脑使用。在网关上准备一个能解析到该电脑的主机名，以及控制设备浏览器信任、与主机名匹配的 HTTPS 证书和私钥。将下方的两个 IP、主机名及 PEM 文件路径换成自己的配置。

```sh
node controller/browser/server.mjs --phone 192.168.1.23 --listen 192.168.1.10 --port 47830 --origin https://remote.example.net:47830 --cert fullchain.pem --key privkey.pem
```

用控制设备打开终端显示的 HTTPS 启动链接。链接中的密钥授予此次运行的网关访问权，只分享给要使用网关的人。Android 设备的配对和访问密码仍由手机验证。网关会处理配对请求、密码验证和备用传输的内容。

## 连接与凭据

| 场景 | 网页端行为 |
| --- | --- |
| 同一局域网 | 网关连接指定手机的 Wi-Fi IPv4 和 DD远程 TLS 端口 47820。 |
| WebSocket 暂时不可用 | 网页端通过 HTTP 轮询画面。单指点按和滑动、导航键、文字输入可继续使用，网关连接恢复后自动切回实时传输。 |
| Tailscale | 网关电脑需已有到手机的 tailnet 路由，两端登录同一 Tailscale 用户。使用手机的 `100.x` 地址和「添加设备 → Tailscale 账号」。此入口支持手动指定地址。Tailcat 邀请配对和自动发现可在原生控制端使用。 |
| 公钥变化 | 网关在向手机发送请求前校验完整公钥指纹。手机重装或地址被另一台设备使用时，重新核对校验码。浏览器按公钥区分各设备的配对令牌。 |
| 刷新或重新打开 | 同一标签页刷新可以沿用网关会话。浏览器保留该手机的配对令牌，访问密码和解锁凭据只用于当前页面。新标签页可通过启动链接进入。 |
| 无法连接 | 检查手机的远程控制开关、所选连接方式、IP，以及网关到手机的连通性。移动浏览器访问网关还需要能解析的主机名和受信任的 HTTPS 证书。 |

## English

Run Node.js 22+ on a trusted computer that can reach your Android host. From the repository root, run the first command above with the phone's Wi-Fi IPv4 address. Open the complete startup link in a browser on that computer. On Android, enable Remote control and open **Add device → Local network → Pairing code**. Compare the three groups of the verification code on both screens, then enter the six-digit pairing code and the phone's access password.

Repeat `--phone` for additional devices. For browsers on another computer, phone or tablet, use the HTTPS command above with your gateway's listening address, DNS name, trusted certificate chain and private key. For a manually addressed Tailscale host, sign the gateway and phone into the same Tailscale user and use the phone's tailnet IPv4 address. The gateway handles password checks and fallback traffic. Direct WebRTC traffic travels between the browser and phone.

The gateway serves the checked-out controller assets. Each upstream TLS connection verifies the owner's chosen Android public key before forwarding data. The startup link grants access to this gateway run. The tab keeps its gateway session in session storage, and the page keeps its Android unlock grant in memory. The browser retains a pairing token per verified device key. To remove a pairing on the phone, revoke the controller in the Android app.

Run the integration tests from the repository root with Node.js and OpenSSL available.

```sh
node --test controller/browser/server.test.mjs
```
