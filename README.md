# Owl — mBot Bluetooth Controller

A browser-based controller for the original Makeblock mBot 1 (mCore) with a tablet-friendly driving pad and a supervised obstacle-avoidance mode.

## Open it

Deploy this repository with GitHub Pages, Vercel, or another static HTTPS host. Open the site in a Web Bluetooth-capable browser (Chrome or Edge on a supported device). Bluetooth access requires HTTPS or localhost.

## mBot 1 setup

1. Fit and power on the mBot 1 Bluetooth 4.0 module.
2. Make sure the mBot is running its normal Makeblock/mBot default firmware. A custom uploaded program may not respond to live protocol commands.
3. Open the hosted Owl page and select **mBot 1 · mCore**.
4. Press **Connect Bluetooth** and choose the Makeblock device (often advertised as `Makeblock_LE`).
5. Lift the wheels clear of the floor for the first brief direction test. Start with a low speed.

The controller uses the mBot 1 Makeblock serial protocol over the BLE UART service/characteristics commonly exposed by the original Bluetooth module (FFE1 / FFE3 write / FFE2 notifications). It sends motor commands to M1 and M2 and requests the front ultrasonic sensor on port 3.

## Safety

- Manual driving is hold-to-move; releasing a direction stops the motors.
- Explore mode checks the front ultrasonic sensor, pauses, reverses and turns when an obstacle is close.
- Keep the robot supervised in a clear area. Ultrasonic sensors can miss soft, narrow, angled or low objects. This is not a safety-rated collision prevention system.
- Use the red STOP control or disconnect to stop the robot. Browser/device disconnects also trigger a stop attempt when possible.

## Compatibility

The first working protocol implementation targets **mBot 1 with mCore and the original BLE Bluetooth module**. The model selector includes mBot2 as a future profile, but CyberPi/mBot2 protocol support is not implemented yet. A 2.4 GHz receiver, Bluetooth dongle, or alternate module may require a different connection path.
