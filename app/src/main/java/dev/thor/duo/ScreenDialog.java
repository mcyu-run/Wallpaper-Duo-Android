package dev.thor.duo;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.Locale;

/** A local draft. No wallpaper or global Android display settings are changed here. */
final class ScreenDialog {
  final MainActivity a;
  final Config edit;
  final EditText[] fields = new EditText[7];
  Screens.Snapshot found = Screens.current;
  final ArrayList<String> targets = new ArrayList<>();
  final LinearLayout body;
  TextView stacked, side, detected;
  CheckBox swap;
  Spinner picker;
  View secondRow, layoutRow, gapRow, firstRow, headings;
  CheckBox manual;
  TextView[] sizes = new TextView[2];

  ScreenDialog(MainActivity activity) {
    a = activity;
    edit = a.cfg.copy();
    body = a.row(true);
    body.setPadding(a.dp(20), a.dp(6), a.dp(20), a.dp(10));
  }

  LinearLayout line(int height, int margin) {
    LinearLayout row = a.row(false);
    a.add(body, row, -1, height, 0, margin);
    return row;
  }

  TextView label(int resource) {
    TextView label = a.text(a.getString(resource), 12, a.MUTED, true);
    label.setGravity(Gravity.CENTER);
    label.setSingleLine();
    label.setAutoSizeTextTypeUniformWithConfiguration(
        9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    return label;
  }

  EditText input(int index, int description) {
    boolean decimal = index == 2 || index == 5 || index == 6;
    EditText input = new EditText(a);
    fields[index] = input;
    input.setTextSize(15);
    input.setImeOptions(
        android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
            | (index == 6
                ? android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                : android.view.inputmethod.EditorInfo.IME_ACTION_NEXT));
    input.setSingleLine(true);
    input.setSelectAllOnFocus(true);
    input.setInputType(
        InputType.TYPE_CLASS_NUMBER | (decimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
    input.setBackground(a.shape(a.SOFT, 8));
    input.setTextColor(a.TEXT);
    input.setHintTextColor(0xffafc5d7);
    input.setGravity(Gravity.CENTER);
    input.setPadding(a.dp(3), 0, a.dp(3), 0);
    input.setContentDescription(
        (index == 6
                ? ""
                : a.getString(index < 3 ? R.string.primary_screen : R.string.secondary_screen)
                    + " ")
            + a.getString(description));
    int value = index == 6 ? edit.gap : edit.screen[index];
    if (index == 6 ? value >= 0 : value > 0)
      input.setText(
          !decimal
              ? String.valueOf(value)
              : String.format(
                  Locale.ROOT, index == 6 ? "%.1f" : "%.2f", value / (index == 6 ? 10f : 100f)));
    return input;
  }

  void hints() {
    Screens.Device second = found.find(edit.secondaryName);
    boolean dual = found.dual(edit, true);
    for (View row : new View[] {layoutRow, gapRow})
      row.setVisibility(dual ? View.VISIBLE : View.GONE);
    headings.setVisibility(manual.isChecked() ? View.VISIBLE : View.GONE);
    firstRow.setVisibility(headings.getVisibility());
    secondRow.setVisibility(dual && manual.isChecked() ? View.VISIBLE : View.GONE);
    sizes[1].setVisibility(dual ? View.VISIBLE : View.GONE);
    detected.setText(
        !dual
            ? a.getString(R.string.single_hint)
            : second == null
                ? a.getString(R.string.simulated_screen)
                : a.getString(R.string.measured_screen, second.name));
    for (int i = 0; i < 2; i++) {
      PanelLayout.Panel p = i == 0 ? found.primary.panel : found.secondPanel(edit.secondaryName);
      sizes[i].setText(
          a.getString(
              R.string.size_overview,
              a.getString(i == 0 ? R.string.primary_screen : R.string.secondary_screen),
              Math.max(p.width, p.height),
              Math.min(p.width, p.height)));
      fields[3 * i].setHint(Integer.toString(Math.max(p.width, p.height)));
      fields[3 * i + 1].setHint(Integer.toString(Math.min(p.width, p.height)));
      fields[3 * i + 2].setHint(String.format(Locale.ROOT, "%.2f", p.inches));
    }
    fields[6].setHint(
        String.format(Locale.ROOT, "%.1f", found.automaticGap(edit.secondaryName) / 10f));
  }

  void arrangement(boolean horizontal) {
    edit.horizontal = horizontal;
    a.style(stacked, !horizontal);
    a.style(side, horizontal);
    swap.setText(horizontal ? R.string.secondary_left : R.string.secondary_top);
  }

  void refreshTargets() {
    found = Screens.current;
    targets.clear();
    targets.add("");
    ArrayList<String> names = new ArrayList<>();
    names.add(a.getString(R.string.auto_screen));
    targets.add("");
    names.add(a.getString(R.string.single_mode));
    targets.add("");
    names.add(a.getString(R.string.dual_mode));
    for (Screens.Device d : found.others) {
      targets.add(d.name);
      names.add(d.name + "  ·  " + d.panel.width + " × " + d.panel.height);
    }
    if (!targets.contains(edit.secondaryName)) {
      targets.add(edit.secondaryName);
      names.add(edit.secondaryName + "  ·  " + a.getString(R.string.offline_screen));
    }
    picker.setOnItemSelectedListener(null);
    ArrayAdapter<String> options =
        new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, names);
    options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    picker.setAdapter(options);
    picker.setSelection(
        edit.secondaryName.isEmpty() ? edit.panelMode : targets.indexOf(edit.secondaryName));
    picker.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> p) {}

          public void onItemSelected(AdapterView<?> p, View v, int i, long id) {
            if (i < 0 || i >= targets.size()) return;
            edit.panelMode = i <= 2 ? i : PanelLayout.AUTO;
            edit.secondaryName = targets.get(i);
            hints();
          }
        });
  }

  void show() {
    LinearLayout targetRow = line(34, 0);
    a.add(targetRow, label(R.string.display_mode), 64, -1, 0, 0);
    picker = new Spinner(a);
    a.add(targetRow, picker, 0, -1, 1, 4);
    detected = a.text("", 12, a.MINT, false);
    a.add(body, detected, -1, -2, 0, 3);
    LinearLayout layouts = line(36, 7);
    layoutRow = layouts;
    stacked = a.button(a.getString(R.string.layout_vertical), v -> arrangement(false));
    side = a.button(a.getString(R.string.layout_horizontal), v -> arrangement(true));
    a.add(layouts, stacked, 0, -1, 1, 0);
    a.add(layouts, side, 0, -1, 1, 6);
    swap = new CheckBox(a);
    swap.setTextColor(a.TEXT);
    swap.setTextSize(12);
    swap.setChecked(edit.reverse);
    a.add(layouts, swap, -2, -1, 0, 5);
    arrangement(edit.horizontal);
    for (int i = 0; i < 2; i++) {
      sizes[i] = a.text("", 12, a.TEXT, false);
      a.add(body, sizes[i], -1, -2, 0, 6);
    }
    manual = new CheckBox(a);
    manual.setText(R.string.calibration);
    manual.setTextColor(a.TEXT);
    manual.setTextSize(13);
    for (int v : edit.screen) if (v > 0) manual.setChecked(true);
    a.add(body, manual, -1, 36, 0, 4);
    int[] cols = {R.string.display_px_w, R.string.display_px_h, R.string.display_inches};
    LinearLayout header = line(22, 6);
    headings = header;
    a.add(header, new View(a), 64, -1, 0, 0);
    for (int id : cols) a.add(header, label(id), 0, -1, 1, 5);
    for (int i = 0; i < 2; i++) {
      LinearLayout row = line(38, 4);
      if (i == 1) secondRow = row;
      else firstRow = row;
      a.add(row, label(i == 0 ? R.string.primary_screen : R.string.secondary_screen), 64, -1, 0, 0);
      for (int j = 0; j < 3; j++) a.add(row, input(i * 3 + j, cols[j]), 0, -1, 1, 5);
    }
    LinearLayout bottom = line(40, 7);
    gapRow = bottom;
    a.add(bottom, label(R.string.gap_mm), -2, -1, 0, 0);
    a.add(bottom, input(6, R.string.gap_mm), 88, -1, 0, 8);
    refreshTargets();
    manual.setOnCheckedChangeListener((v, b) -> hints());
    hints();
    TextView help = a.text(a.getString(R.string.display_help), 12, a.MUTED, false);
    if (a.getResources().getConfiguration().screenWidthDp >= 610) a.add(bottom, help, 0, -1, 1, 12);
    else a.add(body, help, -1, -2, 0, 8);
    ScrollView scroll = new ScrollView(a);
    scroll.addView(body);
    AlertDialog dialog =
        new AlertDialog.Builder(a)
            .setTitle(R.string.screen_setup)
            .setView(scroll)
            .setNeutralButton(R.string.reset_auto, null)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.layer_done, null)
            .create();
    a.screenDialog = this;
    dialog.setOnDismissListener(
        d -> {
          if (a.screenDialog == this) a.screenDialog = null;
          a.immersive();
        });
    dialog.show();
    dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    dialog
        .getButton(DialogInterface.BUTTON_NEUTRAL)
        .setOnClickListener(
            v -> {
              for (EditText f : fields) {
                f.setText("");
                f.setError(null);
              }
              picker.setSelection(0);
              manual.setChecked(false);
              edit.secondaryName = "";
              edit.panelMode = PanelLayout.AUTO;
              swap.setChecked(false);
              arrangement(false);
              hints();
            });
    dialog
        .getButton(DialogInterface.BUTTON_POSITIVE)
        .setOnClickListener(
            v -> {
              if (!readFields()) return;
              edit.reverse = swap.isChecked();
              a.cfg.copyScreens(edit);
              a.sync();
              dialog.dismiss();
            });
  }

  boolean readFields() {
    for (int i = 0; i < fields.length; i++) {
      if (i < 6 && !manual.isChecked()) {
        edit.screen[i] = 0;
        continue;
      }
      if (i >= 3 && !found.dual(edit, true) && !fields[i].getText().toString().isEmpty()) continue;
      EditText field = fields[i];
      String text = field.getText().toString().trim().replace(',', '.');
      boolean inch = i == 2 || i == 5;
      int low = i == 6 ? 0 : inch ? 1 : 64, high = i == 6 ? 200 : inch ? 200 : 16384;
      int scale = i == 6 ? 10 : inch ? 100 : 1;
      int value = i == 6 ? -1 : 0;
      if (!text.isEmpty()) {
        float number;
        try {
          number = Float.parseFloat(text);
        } catch (NumberFormatException e) {
          number = Float.NaN;
        }
        if (!(number >= low && number <= high) || (scale == 1 && Math.round(number) != number)) {
          field.requestFocus();
          field.setError(a.getString(R.string.screen_range, low, high));
          return false;
        }
        value = Math.round(number * scale);
      }
      if (i == 6) edit.gap = value;
      else edit.screen[i] = value;
    }
    return true;
  }
}
