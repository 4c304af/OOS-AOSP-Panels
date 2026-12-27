package dev.oos.nativepanels;

public final class ShareSheetSettingsProvider extends OptionalHostSettingsProvider {
  public ShareSheetSettingsProvider() {
    super(ShareSheetHook.PACKAGE, CombinedQsSettings.SHARE_SHEET);
  }
}
