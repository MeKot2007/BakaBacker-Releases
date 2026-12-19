package android.content;

/**
 * Desktop-реализация android.content.BroadcastReceiver.
 *
 * Класс объявлен на Java намеренно: параметры onReceive получают platform type, как в android.jar,
 * поэтому общий код может объявлять их и как Context / Intent, и как Context? / Intent?.
 */
public abstract class BroadcastReceiver {
    public static final int APK_VALUES_RECEIVED = 1;

    public abstract void onReceive(Context context, Intent intent);

    /**
     * Разрешает продолжить работу после onReceive: на Android процесс остаётся жив до finish();
     * на ПК процесс жив всегда, поэтому PendingResult только отмечает завершение фоновой работы.
     */
    public PendingResult goAsync() {
        return new PendingResult();
    }

    public static final class PendingResult {
        private boolean finished;

        public void finish() {
            finished = true;
        }

        public boolean isFinished() {
            return finished;
        }
    }
}
