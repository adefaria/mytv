# Home Assistant → MyTV MQTT Notifications Integration

This guide documents how to configure Home Assistant to send calendar reminders, task/medication reminders, and filtered Android phone notifications to the **MyTV** Android TV launcher over your local Mosquitto MQTT broker.

## 1. Prerequisites & Endpoint Details

- **MQTT Broker:** `192.168.86.31:1883` (Mosquitto on Jupiter)
- **Notification Topic:** `mytv/notify`
- **Payload Format:** JSON object (recommended) or plain text:
  ```json
  {
    "title": "Short Alert Title",
    "message": "Notification body displayed on the TV"
  }
  ```
- **Display Behavior on TV:** `DoorbellOverlayService` displays a non-focus-stealing overlay card in the top-right corner of the TV screen for 10 seconds over any active app.
- **Ring Doorbell PiP:** Already handled automatically by `MyTV` subscribing to `ring/+/camera/+/ding/state` (`ON`) and streaming `http://192.168.86.31:1984/stream.html?src=front_door&mode=mse,webrtc,mp4,mjpeg`.

Ensure the **MQTT** integration in Home Assistant (**Settings → Devices & Services → MQTT**) is connected to `192.168.86.31:1883`.

---

## 2. Automations (`automations.yaml`)

Add or import the following automations into your Home Assistant `automations.yaml`, replacing entity IDs (such as `calendar.personal` or `sensor.pixel_10_pro_xl_last_notification`) with your actual entity IDs from **Developer Tools → States**.

### A. Calendar Event Reminder (15 Minutes Before Start)

Prerequisite: Add the **Google Calendar** (or **CalDAV** / **Local Calendar**) integration in Home Assistant.

```yaml
- id: mytv_calendar_reminder
  alias: "MyTV: Upcoming Calendar Event"
  description: "Send a TV notification 15 minutes before a calendar event starts."
  trigger:
    - platform: calendar
      event: start
      offset: "-00:15:00"
      entity_id: calendar.personal
  condition: []
  action:
    - action: mqtt.publish
      data:
        topic: mytv/notify
        payload: >-
          {{ {
            "title": "Upcoming Event",
            "message": trigger.calendar_event.summary ~ " in 15 minutes"
          } | tojson }}
  mode: queued
```

### B. Daily Medication / Task Reminder

```yaml
- id: mytv_medication_reminder
  alias: "MyTV: Medication Reminder"
  description: "Send a daily medication reminder to the TV."
  trigger:
    - platform: time
      at: "08:00:00"
    - platform: time
      at: "20:00:00"
  condition: []
  action:
    - action: mqtt.publish
      data:
        topic: mytv/notify
        payload: '{"title": "Medication Reminder", "message": "Time to take your medications"}'
  mode: single
```

### C. Filtered Android Phone Notifications (Home Assistant Companion App)

Prerequisite: On your Android phone, open the **Home Assistant Companion App → Settings → Companion App → Manage Sensors → Last Notification**, enable the sensor, and add only the app packages you want forwarded (for example, Messages or Calendar) to its **Allow List**.

```yaml
- id: mytv_phone_notification_forward
  alias: "MyTV: Forward Phone Notification"
  description: "Forward allow-listed Android phone notifications to MyTV."
  trigger:
    - platform: state
      entity_id: sensor.pixel_10_pro_xl_last_notification
  condition:
    - condition: template
      value_template: >-
        {{ trigger.to_state.state not in ['unknown', 'unavailable', ''] }}
  action:
    - action: mqtt.publish
      data:
        topic: mytv/notify
        payload: >-
          {{ {
            "title": state_attr('sensor.pixel_10_pro_xl_last_notification', 'android.title') | default('Phone Alert', true),
            "message": trigger.to_state.state
          } | tojson }}
  mode: queued
```

---

## 3. Verification

Test from Home Assistant (**Developer Tools → Actions → `mqtt.publish`**) or from Linux:

```bash
mosquitto_pub -h 192.168.86.31 -t mytv/notify \
  -m '{"title": "Test Alert", "message": "Home Assistant is connected to MyTV"}'
```
