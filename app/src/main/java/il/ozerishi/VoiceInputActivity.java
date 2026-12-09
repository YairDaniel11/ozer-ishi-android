package il.ozerishi;

/**
 * נקודת כניסה לאפליקציות אחרות שמבקשות הכתבה (RecognizerIntent.ACTION_RECOGNIZE_SPEECH).
 * כל העבודה ב-DictateActivity; מחלקה נפרדת כי שם מוגדר noHistory, שמונע החזרת תוצאה.
 */
public class VoiceInputActivity extends DictateActivity {
}
