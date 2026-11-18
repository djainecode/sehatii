import { useEffect } from 'react';
import { useDirection } from '@mantine/core';
import { useTranslation } from 'react-i18next';
export function DirectionSync() {
    const { i18n } = useTranslation();
    const { setDirection } = useDirection();
    useEffect(() => {
        const dir = i18n.language.startsWith('ar') ? 'rtl' : 'ltr';
        setDirection(dir);
        document.documentElement.dir = dir;
        document.documentElement.lang = i18n.language;
    }, [i18n.language, setDirection]);
    return null;
}
