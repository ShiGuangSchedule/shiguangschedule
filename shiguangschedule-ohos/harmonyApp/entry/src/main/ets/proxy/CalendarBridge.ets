import { ExportFunction } from '@cpf-kmp-cmp/arkts-annotation';
import { abilityAccessCtrl, common, Permissions } from '@kit.AbilityKit';
import { calendarManager } from '@kit.CalendarKit';
import { util } from '@kit.ArkTS';
import { AppContextHolder } from '../entryability/ContextHolder';

const CALENDAR_PERMISSIONS: Permissions[] = [
  'ohos.permission.READ_CALENDAR',
  'ohos.permission.WRITE_CALENDAR',
];

/** 日程内容。 */
interface CalendarEventPayload {
  title: string;
  startTime: number;
  endTime: number;
  description: string;
  location: string;
  timeZone: string;
  reminderMinutes: number | null;
}

/** 课表及对应的日历内容。 */
interface CalendarTablePayload {
  displayName: string;
  events: CalendarEventPayload[];
}

function getContext(): common.UIAbilityContext {
  const context: common.Context | undefined = AppContextHolder.get();
  if (context === undefined) {
    throw new Error('AppContextHolder is not initialized');
  }
  return context as common.UIAbilityContext;
}

/** 用传入的课表内容整体替换本应用创建的日历合集。 */
@ExportFunction()
export async function replaceCalendars(tablesJson: string): Promise<boolean> {
  try {
    const context: common.UIAbilityContext = getContext();
    const atManager = abilityAccessCtrl.createAtManager();
    const permissionResult = await atManager.requestPermissionsFromUser(context, CALENDAR_PERMISSIONS);
    if (permissionResult.authResults.some((authResult: number) => authResult !== 0)) {
      throw new Error('Calendar permission denied');
    }

    const tables: CalendarTablePayload[] = JSON.parse(tablesJson) as CalendarTablePayload[];
    const manager: calendarManager.CalendarManager = calendarManager.getCalendarManager(context);

    // 删除本应用创建的日历，跳过系统默认日历。
    const defaultCalendar: calendarManager.Calendar = await manager.getCalendar();
    const defaultAccount: calendarManager.CalendarAccount = defaultCalendar.getAccount();
    const ownedCalendars: calendarManager.Calendar[] = await manager.getAllCalendars();
    for (const calendar of ownedCalendars) {
      const account: calendarManager.CalendarAccount = calendar.getAccount();
      if (account.name === defaultAccount.name && account.type === defaultAccount.type) {
        continue;
      }
      await manager.deleteCalendar(calendar);
    }

    for (const table of tables) {
      const account: calendarManager.CalendarAccount = {
        name: util.generateRandomUUID(true),
        type: calendarManager.CalendarType.LOCAL,
        displayName: table.displayName,
      };
      const calendar: calendarManager.Calendar = await manager.createCalendar(account);
      const config: calendarManager.CalendarConfig = {
        enableReminder: true,
      };
      await calendar.setConfig(config);

      for (const event of table.events) {
        const eventLocation: calendarManager.Location = { location: event.location };
        const calendarEvent: calendarManager.Event = {
          type: calendarManager.EventType.NORMAL,
          title: event.title,
          startTime: event.startTime,
          endTime: event.endTime,
          description: event.description,
          location: eventLocation,
          timeZone: event.timeZone,
        };
        if (event.reminderMinutes !== null) {
          calendarEvent.reminderTime = [event.reminderMinutes];
        }
        await calendar.addEvent(calendarEvent);
      }
    }
    return true;
  } catch (error) {
    const detail: string = error instanceof Error ? error.message : JSON.stringify(error);
    throw new Error(`replaceCalendars failed: ${detail}`);
  }
}
