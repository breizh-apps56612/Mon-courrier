package com.fsck.k9.fragment;


import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import androidx.fragment.app.DialogFragment;

import com.fsck.k9.controller.MessagingController;
import app.k9mail.legacy.message.controller.MessagingListener;
import app.k9mail.legacy.message.controller.SimpleMessagingListener;
import com.fsck.k9.ui.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;


public class AttachmentDownloadDialogFragment extends DialogFragment {
    private static final String ARG_SIZE = "size";
    private static final String ARG_MESSAGE = "message";


    private MessagingListener messagingListener;
    private MessagingController messagingController;


    public static AttachmentDownloadDialogFragment newInstance(long size, String message) {
        AttachmentDownloadDialogFragment fragment = new AttachmentDownloadDialogFragment();

        Bundle args = new Bundle();
        args.putLong(ARG_SIZE, size);
        args.putString(ARG_MESSAGE, message);
        fragment.setArguments(args);

        return fragment;
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Bundle args = getArguments();
        long size = args.getLong(ARG_SIZE);
        String message = args.getString(ARG_MESSAGE);

        final SizeUnit sizeUnit = SizeUnit.getAppropriateFor(size);

        int max = sizeUnit.valueInSizeUnit(size);
        View view = getLayoutInflater().inflate(R.layout.attachment_download_dialog, null);
        LinearProgressIndicator bar = view.findViewById(R.id.downloadProgress);
        TextView count = view.findViewById(R.id.downloadCount);
        ((TextView) view.findViewById(R.id.downloadMessage)).setText(message);
        bar.setMax(max);
        count.setText(countText(0, max, sizeUnit));

        messagingListener = new SimpleMessagingListener() {
            @Override
            public void updateProgress(int progress) {
                int done = sizeUnit.valueInSizeUnit(progress);
                view.post(() -> {
                    bar.setProgressCompat(done, false);
                    count.setText(countText(done, max, sizeUnit));
                });
            }
        };

        messagingController = MessagingController.getInstance();
        messagingController.addListener(messagingListener);

        return new MaterialAlertDialogBuilder(requireContext()).setView(view).create();
    }

    private static String countText(int done, int max, SizeUnit sizeUnit) {
        return done + "/" + max + " " + sizeUnit.shortName;
    }

    @Override
    public void onDestroyView() {
        messagingController.removeListener(messagingListener);
        super.onDestroyView();
    }

    @Override
    public void onCancel(DialogInterface dialog) {
        Activity activity = getActivity();
        if (activity != null && activity instanceof AttachmentDownloadCancelListener) {
            AttachmentDownloadCancelListener listener = (AttachmentDownloadCancelListener) activity;
            listener.onProgressCancel(this);
        }

        super.onCancel(dialog);
    }


    private enum SizeUnit {
        BYTE("B", 1L),
        KIBIBYTE("KiB", 1024L),
        MEBIBYTE("MiB", 1024L * 1024L),
        GIBIBYTE("GiB", 1024L * 1024L * 1024L),
        TEBIBYTE("TiB", 1024L * 1024L * 1024L * 1024L),
        PEBIBYTE("PiB", 1024L * 1024L * 1024L * 1024L * 1024L);

        public final String shortName;
        public final long size;


        static SizeUnit getAppropriateFor(long value) {
            for (SizeUnit sizeUnit : values()) {
                if (value < 1024L * 10L * sizeUnit.size) {
                    return sizeUnit;
                }
            }
            return SizeUnit.BYTE;
        }


        SizeUnit(String shortName, long size) {
            this.shortName = shortName;
            this.size = size;
        }

        int valueInSizeUnit(long value) {
            return (int) (value / size);
        }
    }

    public interface AttachmentDownloadCancelListener {
        void onProgressCancel(AttachmentDownloadDialogFragment fragment);
    }
}
