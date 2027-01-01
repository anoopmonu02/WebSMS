package com.smsweb.sms.services.exam;

import com.smsweb.sms.helper.FileHandleHelper;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.exam.PrintHeader;
import com.smsweb.sms.repositories.admin.SchoolRepository;
import com.smsweb.sms.repositories.exam.PrintHeaderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The report header of one branch (name, address, phone, logo ...). The school id always comes from the
 * login session, so one branch cannot read or change another branch's header.
 */
@Service
public class PrintHeaderService {

    private static final Logger log = LoggerFactory.getLogger(PrintHeaderService.class);
    private static final String ENGLISH = "EN";
    private static final String LOCAL = "LOCAL";
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static final long MAX_STAMP_BYTES = 1024 * 1024;

    private final PrintHeaderRepository headers;
    private final SchoolRepository schools;
    private final FileHandleHelper files;

    @Value("${school.image.storage.path}")
    private String logoFolder;

    public PrintHeaderService(PrintHeaderRepository headers, SchoolRepository schools, FileHandleHelper files) {
        this.headers = headers;
        this.schools = schools;
        this.files = files;
    }

    /** What is saved, or the school's own details when nothing has been saved yet. */
    @Transactional(readOnly = true)
    public PrintHeaderForm form(Long schoolId) {
        PrintHeaderForm form = new PrintHeaderForm();
        Optional<PrintHeader> saved = headers.findBySchool_Id(schoolId);
        if (saved.isPresent()) {
            PrintHeader h = saved.get();
            form.setInstitutionName(h.getInstitutionName());
            form.setInstitutionNameLocal(h.getInstitutionNameLocal());
            form.setSubLine(h.getSubLine());
            form.setSubLineLocal(h.getSubLineLocal());
            form.setAddress(h.getAddress());
            form.setAddressLocal(h.getAddressLocal());
            form.setPhone(h.getPhone());
            form.setEmail(h.getEmail());
            form.setWebsite(h.getWebsite());
            form.setReportLanguage(LOCAL.equals(h.getReportLanguage()) ? LOCAL : ENGLISH);
        } else {
            School school = school(schoolId);
            form.setInstitutionName(school.getSchoolName());
            form.setAddress(schoolAddress(school));
            form.setPhone(schoolPhone(school));
            form.setEmail(school.getEmail());
            form.setWebsite(school.getWebsite());
        }
        return form;
    }

    /** The header the exam reports print, in the language chosen on School Profile. */
    @Transactional(readOnly = true)
    public PrintHeaderView forReports(Long schoolId) {
        boolean local = headers.findBySchool_Id(schoolId)
                .map(h -> LOCAL.equals(h.getReportLanguage())).orElse(false);
        return view(schoolId, local);
    }

    /** The header as printed. With local = true each local-language value wins, else the English one is used. */
    @Transactional(readOnly = true)
    public PrintHeaderView view(Long schoolId, boolean local) {
        School school = school(schoolId);
        PrintHeader h = headers.findBySchool_Id(schoolId).orElseGet(PrintHeader::new);
        String name = first(h.getInstitutionName(), school.getSchoolName());
        String subLine = first(h.getSubLine());
        String address = first(h.getAddress(), schoolAddress(school));
        if (local) {
            name = first(h.getInstitutionNameLocal(), name);
            subLine = first(h.getSubLineLocal(), subLine);
            address = first(h.getAddressLocal(), address);
        }
        return new PrintHeaderView(name, subLine, address,
                first(h.getPhone(), schoolPhone(school)),
                first(h.getEmail(), school.getEmail()),
                first(h.getWebsite(), school.getWebsite()),
                logo(schoolId).isPresent());
    }

    /** True when this branch has uploaded its own logo (rather than using the school record's). */
    @Transactional(readOnly = true)
    public boolean hasOwnLogo(Long schoolId) {
        return headers.findBySchool_Id(schoolId).map(h -> existing(h.getLogoFile()).isPresent()).orElse(false);
    }

    /** The logo file of this branch: the uploaded one, else the school record's logo. */
    @Transactional(readOnly = true)
    public Optional<Path> logo(Long schoolId) {
        Optional<Path> own = headers.findBySchool_Id(schoolId).flatMap(h -> existing(h.getLogoFile()));
        return own.isPresent() ? own : existing(school(schoolId).getLogo1());
    }

    /** The principal stamp of this branch, when one has been uploaded. */
    @Transactional(readOnly = true)
    public Optional<Path> stamp(Long schoolId) {
        return headers.findBySchool_Id(schoolId).flatMap(h -> existing(h.getStampFile()));
    }

    @Transactional
    public void save(Long schoolId, PrintHeaderForm form, MultipartFile logo, MultipartFile stamp) {
        PrintHeader header = headers.findBySchool_Id(schoolId).orElseGet(() -> {
            PrintHeader h = new PrintHeader();
            h.setSchool(school(schoolId));
            return h;
        });
        header.setInstitutionName(ExamText.optional(form.getInstitutionName(), "School name", 200));
        header.setInstitutionNameLocal(ExamText.optional(form.getInstitutionNameLocal(), "School name (local language)", 200));
        header.setSubLine(ExamText.optional(form.getSubLine(), "Sub line", 200));
        header.setSubLineLocal(ExamText.optional(form.getSubLineLocal(), "Sub line (local language)", 200));
        header.setAddress(ExamText.optional(form.getAddress(), "Address", 500));
        header.setAddressLocal(ExamText.optional(form.getAddressLocal(), "Address (local language)", 500));
        header.setReportLanguage(LOCAL.equals(form.getReportLanguage()) ? LOCAL : ENGLISH);
        header.setPhone(ExamText.optional(form.getPhone(), "Phone", 100));
        String email = ExamText.optional(form.getEmail(), "Email", 100);
        if (email != null && !EMAIL.matcher(email).matches()) {
            throw new IllegalArgumentException("Enter a valid email.");
        }
        header.setEmail(email);
        header.setWebsite(ExamText.optional(form.getWebsite(), "Website", 100));

        String oldLogo = header.getLogoFile();
        String oldStamp = header.getStampFile();
        /* Checked before anything is stored, so a wrong stamp leaves no stray logo file behind. */
        byte[] newStamp = stamp != null && !stamp.isEmpty() ? readStamp(stamp) : null;
        if (logo != null && !logo.isEmpty()) {
            header.setLogoFile(store(logo));
        } else if (form.isRemoveLogo()) {
            header.setLogoFile(null);
        }
        if (newStamp != null) {
            header.setStampFile(storeStamp(newStamp));
        } else if (form.isRemoveStamp()) {
            header.setStampFile(null);
        }
        headers.save(header);
        deleteReplaced(oldLogo, header.getLogoFile());
        deleteReplaced(oldStamp, header.getStampFile());
    }

    private void deleteReplaced(String old, String current) {
        if (old != null && !old.equals(current)) {
            existing(old).ifPresent(path -> {
                try {
                    Files.delete(path);
                } catch (IOException e) {
                    log.warn("Could not delete old report picture {}: {}", old, e.getMessage());
                }
            });
        }
    }

    /** The stamp must really be a PNG picture; its name and declared type are not trusted. */
    private static byte[] readStamp(MultipartFile stamp) {
        String problem = "The principal stamp must be a PNG picture of at most 1 MB and 2000 x 2000 pixels.";
        if (stamp.getSize() > MAX_STAMP_BYTES) {
            throw new IllegalArgumentException(problem);
        }
        try {
            byte[] bytes = stamp.getBytes();
            try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
                if (!readers.hasNext()) {
                    throw new IllegalArgumentException(problem);
                }
                ImageReader reader = readers.next();
                try {
                    reader.setInput(in);
                    /* The size is read from the header first, so a huge picture is never decoded. */
                    if (!"png".equalsIgnoreCase(reader.getFormatName())
                            || reader.getWidth(0) > 2000 || reader.getHeight(0) > 2000) {
                        throw new IllegalArgumentException(problem);
                    }
                    reader.read(0);
                } finally {
                    reader.dispose();
                }
            }
            return bytes;
        } catch (IOException e) {
            throw new IllegalArgumentException(problem);
        }
    }

    private String storeStamp(byte[] bytes) {
        String name = "stamp-" + UUID.randomUUID() + ".png";
        try {
            Path folder = Paths.get(logoFolder).toAbsolutePath().normalize();
            Files.createDirectories(folder);
            Files.write(folder.resolve(name), bytes);
            return name;
        } catch (IOException e) {
            log.error("Could not save the principal stamp", e);
            throw new IllegalArgumentException("Could not save the stamp file.");
        }
    }

    private String store(MultipartFile logo) {
        if (!files.checkValidImageFileAndSize(logo)) {
            throw new IllegalArgumentException("The logo must be a PNG, JPG or GIF picture of at most 2 MB.");
        }
        try {
            String stored = files.saveImage("school", logo);
            // saveImage reports failures as a sentence instead of throwing.
            if (existing(stored).isEmpty()) {
                throw new IllegalArgumentException("Could not save the logo file.");
            }
            return stored;
        } catch (IOException e) {
            log.error("Could not save the report logo", e);
            throw new IllegalArgumentException("Could not save the logo file.");
        }
    }

    private Optional<Path> existing(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return Optional.empty();
        }
        Path folder = Paths.get(logoFolder).toAbsolutePath().normalize();
        try {
            Path file = folder.resolve(fileName).normalize();
            return file.startsWith(folder) && Files.isRegularFile(file) ? Optional.of(file) : Optional.empty();
        } catch (java.nio.file.InvalidPathException e) {
            return Optional.empty();
        }
    }

    private School school(Long schoolId) {
        return schools.findById(schoolId).orElseThrow(() -> new IllegalArgumentException("School not found."));
    }

    private static String schoolAddress(School school) {
        List<String> parts = new ArrayList<>();
        if (!first(school.getAddress()).isEmpty()) {
            parts.add(school.getAddress().trim());
        }
        if (school.getCity() != null) {
            String city = first(school.getCity().getCityName());
            if (!city.isEmpty() && !first(school.getAddress()).toLowerCase().contains(city.toLowerCase())) {
                parts.add(city);
            }
        }
        String address = String.join(", ", parts);
        String pin = first(school.getPincode());
        return pin.isEmpty() || address.contains(pin) ? address : (address + " - " + pin).trim();
    }

    private static String schoolPhone(School school) {
        String one = first(school.getMobile1());
        String two = first(school.getMobile2());
        return one.isEmpty() ? two : two.isEmpty() || two.equals(one) ? one : one + ", " + two;
    }

    /** The first value that is not blank, trimmed; "" when there is none. */
    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }
}
